package io.github.hwanggwiman.newsaggregator.service.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import io.github.hwanggwiman.newsaggregator.domain.SourceLabels;
import io.github.hwanggwiman.newsaggregator.dto.OpmlImportResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class OpmlReaderTest {

    private static byte[] resource(String name) throws IOException {
        try (InputStream in = OpmlReaderTest.class.getResourceAsStream("/opml/" + name)) {
            return in.readAllBytes();
        }
    }

    private static OpmlReader.Result read(String xml) {
        return OpmlReader.read(xml.getBytes(StandardCharsets.UTF_8));
    }

    private static String opml(String body) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><opml version=\"2.0\"><body>" + body + "</body></opml>";
    }

    @Test
    void readsFeedsWithFolderLabelsInFileOrder() throws IOException {
        OpmlReader.Result result = OpmlReader.read(resource("subscriptions.opml"));

        assertThat(result.feeds())
                .extracting(OpmlReader.Candidate::url, OpmlReader.Candidate::name, OpmlReader.Candidate::labels)
                .containsExactly(
                        tuple("https://news.example.com/economy.xml", "경제 뉴스", List.of("경제")),
                        // 두 폴더에 있는 피드는 하나로: 처음 이름, 라벨은 합침(바깥 폴더부터)
                        tuple("https://blog.example.org/atom.xml", "같은 피드", List.of("경제", "기술", "개발")),
                        // 등록과 같은 형태: 한글 도메인은 punycode
                        tuple("https://xn--bj0bj06e.kr/rss", "한글 도메인", List.of("기술", "개발")),
                        // category는 경로의 마지막 부분
                        tuple("http://plain.example.net/feed", "폴더 밖", List.of("국내", "공공")),
                        // title이 비면 text
                        tuple("https://text-only.example.com/rss", "텍스트만", List.of()),
                        tuple("https://no-name.example.com/rss", null, List.of()),
                        // 서른 자를 넘는 폴더 이름은 라벨로 저장할 수 없어 버린다
                        tuple("https://long-folder.example.com/rss", "긴 폴더 안", List.of()));
    }

    @Test
    void reportsFeedsThatCannotBeRegistered() throws IOException {
        OpmlReader.Result result = OpmlReader.read(resource("subscriptions.opml"));

        assertThat(result.skipped()).containsExactly(
                new OpmlImportResponse.Skipped("FTP 피드", "ftp://files.example.com/feed.xml", "http/https 주소가 아님"),
                new OpmlImportResponse.Skipped("빈 주소", "", "피드 주소(xmlUrl)가 비어 있음"));
    }

    @Test
    void followsEncodingInXmlDeclaration() throws IOException {
        OpmlReader.Result result = OpmlReader.read(resource("euc-kr.opml"));

        assertThat(result.feeds()).containsExactly(
                new OpmlReader.Candidate("https://euc-kr.example.com/rss", "한국어 피드", List.of("국내 뉴스")));
    }

    @Test
    void readsUtf8WithBom() {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] xml = opml("<outline text=\"뉴스 &amp; 경제\" xmlUrl=\"https://a.example.com/rss?a=1&amp;b=2\"/>")
                .getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[bom.length + xml.length];
        System.arraycopy(bom, 0, bytes, 0, bom.length);
        System.arraycopy(xml, 0, bytes, bom.length, xml.length);

        assertThat(OpmlReader.read(bytes).feeds()).containsExactly(
                new OpmlReader.Candidate("https://a.example.com/rss?a=1&b=2", "뉴스 & 경제", List.of()));
    }

    @Test
    void readsUtf16() {
        byte[] bytes = ("<?xml version=\"1.0\" encoding=\"UTF-16\"?><opml><body>"
                + "<outline text=\"한국어\" xmlUrl=\"https://a.example.com/rss\"/></body></opml>")
                .getBytes(StandardCharsets.UTF_16);

        assertThat(OpmlReader.read(bytes).feeds()).extracting(OpmlReader.Candidate::name).containsExactly("한국어");
    }

    @Test
    void laterNameFillsMissingNameOfSameFeed() {
        OpmlReader.Result result = read(opml("""
                <outline xmlUrl="https://a.example.com/rss"/>
                <outline text="이름" xmlUrl="https://a.example.com/rss"/>
                <outline text="다른 이름" xmlUrl="https://a.example.com/rss"/>
                """));

        assertThat(result.feeds()).extracting(OpmlReader.Candidate::name).containsExactly("이름");
    }

    @Test
    void nameIsCleanedForSourceNameRules() {
        OpmlReader.Result result = read(opml(
                "<outline title=\"  줄&#10;바꿈&#9;탭  \" xmlUrl=\"https://a.example.com/rss\"/>"));

        assertThat(result.feeds()).extracting(OpmlReader.Candidate::name).containsExactly("줄 바꿈 탭");
    }

    @Test
    void labelsAreNormalizedDeduplicatedAndLimited() {
        // 12단계로 중첩된 폴더 + category: 공백 정리, 같은 이름은 하나, 최대 10개(바깥 폴더부터)
        String open = IntStream.rangeClosed(1, 12)
                .mapToObj(i -> "<outline text=\" 폴더　" + i + " \">").reduce("", String::concat);
        String close = "</outline>".repeat(12);
        OpmlReader.Result result = read(opml(open
                + "<outline xmlUrl=\"https://a.example.com/rss\" category=\"/폴더 1,/x/y/,\"/>" + close));

        List<String> labels = result.feeds().getFirst().labels();
        assertThat(labels).hasSize(SourceLabels.MAX_PER_SOURCE);
        assertThat(labels).startsWith("폴더 1", "폴더 2").endsWith("폴더 10");
    }

    @Test
    void categoryUsesLastSegmentOfEachPath() {
        OpmlReader.Result result = read(opml(
                "<outline xmlUrl=\"https://a.example.com/rss\" category=\"/뉴스/국내/, 공공 ,/,\"/>"));

        assertThat(result.feeds().getFirst().labels()).containsExactly("국내", "공공");
    }

    @Test
    void feedInsideFeedOutlineDoesNotUseItAsFolder() {
        OpmlReader.Result result = read(opml("""
                <outline text="피드" xmlUrl="https://a.example.com/rss">
                  <outline text="안쪽" xmlUrl="https://b.example.com/rss"/>
                </outline>
                """));

        assertThat(result.feeds()).extracting(OpmlReader.Candidate::labels).containsExactly(List.of(), List.of());
    }

    @Test
    void attributeNamesAreCaseInsensitive() {
        OpmlReader.Result result = read(opml("<outline TEXT=\"이름\" xmlurl=\"https://a.example.com/rss\"/>"));

        assertThat(result.feeds()).containsExactly(
                new OpmlReader.Candidate("https://a.example.com/rss", "이름", List.of()));
    }

    @Test
    void outlinesOutsideBodyAreIgnored() {
        OpmlReader.Result result = read("""
                <opml><head><outline xmlUrl="https://head.example.com/rss"/></head>
                <body><outline xmlUrl="https://body.example.com/rss"/></body></opml>
                """);

        assertThat(result.feeds()).extracting(OpmlReader.Candidate::url).containsExactly("https://body.example.com/rss");
    }

    @Test
    void opmlWithoutBodyHasNoFeeds() {
        OpmlReader.Result result = read("<opml version=\"2.0\"><head><title>빈 목록</title></head></opml>");

        assertThat(result.feeds()).isEmpty();
        assertThat(result.skipped()).isEmpty();
    }

    @Test
    void externalEntityIsNotFetched() {
        // DTD의 외부 엔티티(XXE)를 펼치지 않는다: 서버 파일 내용이 응답에 섞이면 안 된다
        OpmlReader.Result result = read("""
                <?xml version="1.0"?>
                <!DOCTYPE opml [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <opml><body><outline text="&secret;" xmlUrl="https://a.example.com/rss"/></body></opml>
                """);

        assertThat(result.feeds()).extracting(OpmlReader.Candidate::name).containsExactly("&secret;");
    }

    @Test
    void entityExpansionBombIsNotExpanded() {
        // 엔티티 폭탄(billion laughs): 펼치면 10^9 글자. 펼치지 않으므로 바로 끝난다
        StringBuilder dtd = new StringBuilder("<!DOCTYPE opml [<!ENTITY e0 \"lol\">");
        for (int i = 1; i <= 9; i++) {
            dtd.append("<!ENTITY e").append(i).append(" \"").append(("&e" + (i - 1) + ";").repeat(10)).append("\">");
        }
        dtd.append("]>");
        String xml = dtd + "<opml><body><outline text=\"&e9;\" xmlUrl=\"https://a.example.com/rss\"/></body></opml>";

        long start = System.nanoTime();
        OpmlReader.Result result = read(xml);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        assertThat(result.feeds()).extracting(OpmlReader.Candidate::name).containsExactly("&e9;");
    }

    @Test
    void rejectsFileWhoseRootIsNotOpml() {
        assertThatThrownBy(() -> read("<!DOCTYPE html><html><body><p>안녕</p></body></html>"))
                .isInstanceOf(InvalidOpmlException.class)
                .hasMessageContaining("OPML 파일이 아닙니다");
        assertThatThrownBy(() -> read("<rss version=\"2.0\"><channel></channel></rss>"))
                .isInstanceOf(InvalidOpmlException.class);
    }

    @Test
    void rejectsNonXml() {
        assertThatThrownBy(() -> OpmlReader.read(new byte[] {0, 1, 2, 3, (byte) 0xFF}))
                .isInstanceOf(InvalidOpmlException.class);
        assertThatThrownBy(() -> OpmlReader.read(new byte[0]))
                .isInstanceOf(InvalidOpmlException.class);
    }

    @Test
    void acceptsUpToMaxEntries() {
        assertThat(read(opml(outlines(OpmlReader.MAX_ENTRIES))).feeds()).hasSize(OpmlReader.MAX_ENTRIES);
    }

    @Test
    void rejectsMoreThanMaxEntriesInsteadOfCutting() {
        assertThatThrownBy(() -> read(opml(outlines(OpmlReader.MAX_ENTRIES + 1))))
                .isInstanceOf(InvalidOpmlException.class)
                .hasMessageContaining(OpmlReader.MAX_ENTRIES + "개를 넘습니다");
    }

    @Test
    void sameFeedInManyFoldersCountsOnce() {
        // Feedly처럼 같은 피드를 폴더마다 다시 적어도 개수는 서로 다른 주소로 센다
        String folders = IntStream.range(0, 3)
                .mapToObj(i -> "<outline text=\"폴더" + i + "\">" + outlines(OpmlReader.MAX_ENTRIES) + "</outline>")
                .reduce("", String::concat);

        assertThat(read(opml(folders)).feeds()).hasSize(OpmlReader.MAX_ENTRIES);
    }

    private static String outlines(int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> "<outline text=\"피드 " + i + "\" xmlUrl=\"https://example.com/" + i + ".xml\"/>")
                .reduce("", String::concat);
    }
}
