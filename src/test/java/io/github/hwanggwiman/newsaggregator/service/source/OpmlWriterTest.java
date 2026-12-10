package io.github.hwanggwiman.newsaggregator.service.source;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.Test;

class OpmlWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-10T03:04:05Z");

    private static String write(OpmlWriter.Entry... entries) {
        return new String(OpmlWriter.write(List.of(entries), NOW), StandardCharsets.UTF_8);
    }

    private static Element body(String xml) {
        Document document = Jsoup.parse(xml, "", Parser.xmlParser());
        return document.selectFirst("opml > body");
    }

    @Test
    void writesOpml2WithHead() {
        String xml = write();

        assertThat(xml).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        Document document = Jsoup.parse(xml, "", Parser.xmlParser());
        assertThat(document.selectFirst("opml").attr("version")).isEqualTo("2.0");
        assertThat(document.selectFirst("opml > head > title").text()).isEqualTo("News-Aggregator 소스");
        // OPML 2.0의 날짜는 RFC 822
        assertThat(document.selectFirst("opml > head > dateCreated").text()).isEqualTo("Thu, 10 Dec 2026 03:04:05 GMT");
        assertThat(body(xml).children()).isEmpty();
    }

    @Test
    void labelsBecomeFoldersSortedByNameAndUnlabeledFeedsFollowAtTopLevel() {
        String xml = write(
                new OpmlWriter.Entry("나 피드", "https://b.example.com/rss", Set.of("경제", "공공")),
                new OpmlWriter.Entry("가 피드", "https://a.example.com/rss", Set.of("경제")),
                new OpmlWriter.Entry("라벨 없음", "https://c.example.com/rss", Set.of()));

        Element body = body(xml);
        // 폴더는 라벨 이름순, 폴더 안은 이름순. 라벨이 여럿이면 폴더마다 한 번씩
        assertThat(body.children()).extracting(e -> e.attr("text")).containsExactly("경제", "공공", "라벨 없음");
        Element economy = body.child(0);
        assertThat(economy.hasAttr("xmlUrl")).isFalse();
        assertThat(economy.attr("title")).isEqualTo("경제");
        assertThat(economy.children()).extracting(e -> e.attr("xmlUrl"))
                .containsExactly("https://a.example.com/rss", "https://b.example.com/rss");
        assertThat(body.child(1).children()).extracting(e -> e.attr("xmlUrl"))
                .containsExactly("https://b.example.com/rss");

        Element unlabeled = body.child(2);
        assertThat(unlabeled.attr("type")).isEqualTo("rss");
        assertThat(unlabeled.attr("title")).isEqualTo("라벨 없음");
        assertThat(unlabeled.attr("xmlUrl")).isEqualTo("https://c.example.com/rss");
    }

    @Test
    void sameNameIsOrderedByUrl() {
        Element body = body(write(
                new OpmlWriter.Entry("같은 이름", "https://b.example.com/rss", Set.of()),
                new OpmlWriter.Entry("같은 이름", "https://a.example.com/rss", Set.of())));

        assertThat(body.children()).extracting(e -> e.attr("xmlUrl"))
                .containsExactly("https://a.example.com/rss", "https://b.example.com/rss");
    }

    @Test
    void escapesSpecialCharacters() {
        String xml = write(new OpmlWriter.Entry("A & B <\"뉴스\"> 'q'", "https://a.example.com/rss?x=1&y=2",
                Set.of("R&D <연구>")));

        assertThat(xml).contains("&amp;", "&lt;").doesNotContain("A & B", "x=1&y=2");
        Element folder = body(xml).child(0);
        assertThat(folder.attr("text")).isEqualTo("R&D <연구>");
        assertThat(folder.child(0).attr("text")).isEqualTo("A & B <\"뉴스\"> 'q'");
        assertThat(folder.child(0).attr("xmlUrl")).isEqualTo("https://a.example.com/rss?x=1&y=2");
    }

    @Test
    void readingWhatWasWrittenGivesBackUrlsNamesAndLabels() {
        byte[] written = OpmlWriter.write(List.of(
                new OpmlWriter.Entry("경제 뉴스", "https://a.example.com/rss", Set.of("경제", "공공")),
                new OpmlWriter.Entry("한글 도메인", "https://xn--bj0bj06e.kr/rss", Set.of()),
                new OpmlWriter.Entry("기술 & 개발", "https://b.example.com/atom.xml?x=1&y=2", Set.of("기술"))), NOW);

        OpmlReader.Result result = OpmlReader.read(written);

        assertThat(result.skipped()).isEmpty();
        assertThat(result.feeds()).containsExactlyInAnyOrder(
                new OpmlReader.Candidate("https://a.example.com/rss", "경제 뉴스", List.of("경제", "공공")),
                new OpmlReader.Candidate("https://xn--bj0bj06e.kr/rss", "한글 도메인", List.of()),
                new OpmlReader.Candidate("https://b.example.com/atom.xml?x=1&y=2", "기술 & 개발", List.of("기술")));
    }
}
