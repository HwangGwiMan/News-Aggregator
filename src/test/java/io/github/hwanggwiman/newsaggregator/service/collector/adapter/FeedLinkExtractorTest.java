package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FeedLinkExtractorTest {

    private static final String SITE = "https://news.example.com/index.html";

    private final FeedLinkExtractor extractor = new FeedLinkExtractor();

    private List<FeedLink> extract(String html) {
        return extractor.extract(SITE, html(html, "text/html; charset=UTF-8"));
    }

    private static FetchResult html(String body, String contentType) {
        return new FetchResult(body.getBytes(StandardCharsets.UTF_8), contentType);
    }

    @Test
    void findsRssAndAtomLinksInDocumentOrder() {
        List<FeedLink> feeds = extractor.extract(SITE,
                new FetchResult(TestHttpServer.readResource("/pages/feed-links.html"), "text/html"));

        assertThat(feeds).containsExactly(
                // 제목의 줄 바꿈·연속 공백은 하나로
                new FeedLink("https://news.example.com/rss/all.xml", "전체 기사", FeedFormat.RSS),
                // rel 대소문자 무시, type의 charset 파라미터 무시, 상대 href는 페이지 주소 기준, 엔티티는 풀린 글자
                new FeedLink("https://news.example.com/atom/economy.xml", "경제 & 산업", FeedFormat.ATOM),
                // 같은 주소(절대 주소로 다시 적은 것)는 하나로 합치고 먼저 나온 제목을 쓴다
                // rel의 다른 낱말("alternate feed"), 프로토콜 상대 주소
                new FeedLink("https://cdn.example.org/sports.xml", null, FeedFormat.RSS),
                // 빈 제목은 null
                new FeedLink("https://news.example.com/rss/untitled.xml", null, FeedFormat.RSS));
    }

    @Test
    void resolvesRelativeLinksAgainstReceivedUrlThenBaseHref() {
        String page = "<link rel=alternate type=application/rss+xml href=feed.xml>";

        // 리다이렉트됐으면 받은 주소가 기준 (HtmlAdapter와 같음)
        FetchResult redirected = new FetchResult(page.getBytes(StandardCharsets.UTF_8), "text/html",
                CacheValidators.NONE, "https://moved.example.com/home/");
        assertThat(extractor.extract(SITE, redirected)).extracting(FeedLink::url)
                .containsExactly("https://moved.example.com/home/feed.xml");

        // base href가 있으면 그것
        assertThat(extract("<base href=\"https://static.example.com/feeds/\">" + page)).extracting(FeedLink::url)
                .containsExactly("https://static.example.com/feeds/feed.xml");
    }

    @Test
    void urlsAreInRegistrationForm() {
        // 등록과 같은 형태여야 "이미 등록됨" 비교와 화면의 등록 요청이 같은 문자열을 쓴다
        assertThat(extract("<link rel=alternate type=application/rss+xml href=\"https://한글.kr/rss\">"))
                .extracting(FeedLink::url).containsExactly("https://xn--bj0bj06e.kr/rss");
    }

    @Test
    void noFeedLinksIsEmptyNotError() {
        // 사이트가 피드를 알려 주지 않는 것이지 입력이 틀린 것이 아니다
        assertThat(extract("<html><head><title>피드 없음</title></head><body><a href=/rss>RSS</a></body></html>"))
                .isEmpty();
    }

    @Test
    void returnsAtMostMaxFeeds() {
        String links = IntStream.rangeClosed(1, FeedLinkExtractor.MAX_FEEDS + 5)
                .mapToObj(i -> "<link rel=alternate type=application/rss+xml href=/rss/" + i + ".xml>")
                .collect(Collectors.joining());

        List<FeedLink> feeds = extract(links);

        assertThat(feeds).hasSize(FeedLinkExtractor.MAX_FEEDS);
        assertThat(feeds.getFirst().url()).isEqualTo("https://news.example.com/rss/1.xml");
    }

    @Test
    void duplicatesDoNotCountTowardsMax() {
        String same = "<link rel=alternate type=application/rss+xml href=/rss/same.xml>".repeat(30);

        assertThat(extract(same + "<link rel=alternate type=application/atom+xml href=/atom.xml>"))
                .extracting(FeedLink::url)
                .containsExactly("https://news.example.com/rss/same.xml", "https://news.example.com/atom.xml");
    }

    @Test
    void longTitleIsCutToSourceNameLength() {
        // 화면이 이 제목으로 이름 칸을 채운다. 그대로 등록해도 이름 길이 검증에 걸리지 않아야 한다
        String title = "가".repeat(Source.MAX_NAME_LENGTH - 1) + "😀끝";

        List<FeedLink> feeds = extract("<link rel=alternate type=application/rss+xml href=/rss title=\"" + title + "\">");

        // 99글자 + 이모지(두 칸)는 100칸을 넘으므로 이모지를 반으로 자르지 않고 뺀다
        assertThat(feeds.getFirst().title()).isEqualTo("가".repeat(Source.MAX_NAME_LENGTH - 1));
    }

    @Test
    void controlCharactersInTitleBecomeSpaces() {
        assertThat(FeedLinkExtractor.title("전체\u0000기사\t 모음　")).isEqualTo("전체 기사 모음");
        assertThat(FeedLinkExtractor.title("   ")).isNull();
    }

    @Test
    void feedItselfIsTheOnlyCandidate() {
        // 사용자가 사이트 주소 대신 피드 주소를 넣은 경우: 넣은 주소가 후보 (Content-Type이 틀려도 내용으로 판단)
        FetchResult feed = new FetchResult(TestHttpServer.readResource("/feeds/rss2.xml"), "text/html");

        assertThat(extractor.extract("https://news.example.com/rss", feed))
                .containsExactly(new FeedLink("https://news.example.com/rss", "테스트 뉴스", FeedFormat.RSS));
    }

    @Test
    void atomFeedItselfIsAtom() {
        FetchResult feed = new FetchResult(TestHttpServer.readResource("/feeds/atom.xml"), "application/atom+xml",
                CacheValidators.NONE, "https://moved.example.com/atom");

        // 리다이렉트됐어도 후보는 넣은 주소 (받은 주소는 응답의 finalUrl로 따로 알려 준다)
        assertThat(extractor.extract("https://news.example.com/atom", feed))
                .containsExactly(new FeedLink("https://news.example.com/atom", "테스트 Atom", FeedFormat.ATOM));
    }

    @Test
    void feedTitleMarkupIsRemoved() {
        String rss = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0"><channel><title>경제 &lt;b&gt;속보&lt;/b&gt;</title>
                <link>https://news.example.com/</link><description>x</description></channel></rss>
                """;

        assertThat(extractor.extract(SITE, html(rss, "application/rss+xml")))
                .extracting(FeedLink::title).containsExactly("경제 속보");
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/png", "application/json", "application/pdf"})
    void neitherFeedNorHtmlIsRejected(String contentType) {
        assertThatThrownBy(() -> extractor.extract(SITE, html("{\"x\": 1}", contentType)))
                .isInstanceOf(AdapterException.class)
                .hasMessageContaining("피드도 HTML 페이지도 아님")
                .hasMessageContaining(contentType);
    }

    @Test
    void brokenXmlFeedReportsWhyItCouldNotBeRead() {
        // 피드라고 내보냈지만 깨진 경우: "HTML이 아님"보다 왜 못 읽었는지가 도움이 된다
        FetchResult broken = new FetchResult(TestHttpServer.readResource("/feeds/broken.xml"), "application/rss+xml");

        assertThatThrownBy(() -> extractor.extract(SITE, broken))
                .isInstanceOf(AdapterException.class)
                .hasMessageStartingWith("피드를 읽을 수 없음");
    }

    @Test
    void missingContentTypeIsReadAsHtml() {
        assertThat(extractor.extract(SITE, html("<link rel=alternate type=application/rss+xml href=/rss>", null)))
                .extracting(FeedLink::url).containsExactly("https://news.example.com/rss");
    }
}
