package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 가짜 페이지(src/test/resources/pages)로 선택자 적용, 기본값, 상대 링크, 인코딩, 실패 기준을 확인한다. */
class HtmlAdapterTest {

    private static final String PAGE_URL = "https://news.example.com/list/today";
    private static final HtmlSelectors FULL = new HtmlSelectors(
            "ul.news > li", "a.headline", null, "p.lead", "time", "Asia/Seoul");

    private final HtmlAdapter adapter = new HtmlAdapter();

    private List<RawArticle> adapt(HtmlSelectors selectors, String page, String contentType) {
        return adapt(selectors, TestHttpServer.readResource("/pages/" + page), contentType);
    }

    private List<RawArticle> adapt(HtmlSelectors selectors, byte[] body, String contentType) {
        Source source = new Source("HTML 소스", SourceType.HTML, PAGE_URL, selectors, Instant.now());
        return adapter.adapt(source, new FetchResult(body, contentType));
    }

    private static HtmlSelectors itemOnly(String itemSelector) {
        return new HtmlSelectors(itemSelector, null, null, null, null, null);
    }

    @Test
    void extractsArticlesWithSelectors() {
        List<RawArticle> articles = adapt(FULL, "news-list.html", "text/html; charset=UTF-8");

        // 머리말/꼬리말의 링크는 기사 요소 밖이라 들어오지 않는다.
        assertThat(articles).hasSize(4);
        // 제목과 요약은 내부 HTML 그대로(엔티티, 태그 포함). 정리는 Normalizer가 한다.
        assertThat(articles.getFirst()).isEqualTo(new RawArticle(
                "첫 번째 &amp; 기사", "https://news.example.com/news/1", "첫 기사 <b>요약</b>", null,
                Instant.parse("2026-12-04T01:00:00Z"), List.of(PAGE_URL)));
        // 절대 URL은 그대로, "날짜 시각"(공백 구분, 시간대 없음)은 설정한 시간대로
        assertThat(articles.get(1)).isEqualTo(new RawArticle(
                "두 번째 기사", "https://other.example.org/story?id=2", null, null,
                Instant.parse("2026-12-04T00:30:00Z"), List.of(PAGE_URL)));
        // 링크가 없으면 url(과 기본 제목)이 null → Normalizer가 이 기사만 건너뛴다
        assertThat(articles.get(2).url()).isNull();
        // 상대 경로는 페이지 주소 기준, "3시간 전"은 읽지 않는다
        assertThat(articles.get(3).url()).isEqualTo("https://news.example.com/list/detail/4");
        assertThat(articles.get(3).publishedAt()).isNull();
    }

    @Test
    void linkAndTitleDefaultToFirstAnchorInItem() {
        List<RawArticle> articles = adapt(itemOnly("ul.news > li"), "news-list.html", null);

        assertThat(articles.getFirst().url()).isEqualTo("https://news.example.com/news/1");
        assertThat(articles.getFirst().title()).isEqualTo("첫 번째 &amp; 기사");
        // 기본값은 "첫 a[href]"라서 이미지 링크가 먼저 오는 페이지는 linkSelector가 필요하다.
        assertThat(articles.get(1).url()).isEqualTo("https://news.example.com/news/2");
        assertThat(articles.get(1).title()).startsWith("<img");
        assertThat(articles.getFirst().summary()).isNull();
        assertThat(articles.getFirst().publishedAt()).isNull();
    }

    @Test
    void offsetLessTimesAreDroppedWithoutTimeZone() {
        HtmlSelectors noZone = new HtmlSelectors("ul.news > li", "a.headline", null, null, "time", null);

        List<RawArticle> articles = adapt(noZone, "news-list.html", null);

        assertThat(articles.getFirst().publishedAt()).isEqualTo(Instant.parse("2026-12-04T01:00:00Z")); // 오프셋 있음
        assertThat(articles.get(1).publishedAt()).isNull();                                           // 오프셋 없음
    }

    @Test
    void itemElementItselfCanBeTheLink() {
        byte[] page = """
                <div id="list"><a class="item" href="/a">가</a><a class="item" href="/b">나</a></div>
                """.getBytes(StandardCharsets.UTF_8);

        List<RawArticle> articles = adapt(itemOnly("a.item"), page, "text/html");

        assertThat(articles).extracting(RawArticle::url)
                .containsExactly("https://news.example.com/a", "https://news.example.com/b");
        assertThat(articles).extracting(RawArticle::title).containsExactly("가", "나");
    }

    @Test
    void titleSelectorAndMetaContentForPublishedAt() {
        byte[] page = """
                <article>
                  <h2>제목은 여기</h2>
                  <a href="/read/1">더 보기</a>
                  <meta itemprop="datePublished" content="2026-12-04T01:00:00Z">
                </article>
                """.getBytes(StandardCharsets.UTF_8);
        HtmlSelectors selectors = new HtmlSelectors("article", null, "h2", null, "meta[itemprop=datePublished]", null);

        RawArticle article = adapt(selectors, page, "text/html").getFirst();

        assertThat(article.title()).isEqualTo("제목은 여기");
        assertThat(article.url()).isEqualTo("https://news.example.com/read/1");
        assertThat(article.publishedAt()).isEqualTo(Instant.parse("2026-12-04T01:00:00Z"));
    }

    @Test
    void baseHrefChangesBaseForRelativeLinks() {
        RawArticle article = adapt(itemOnly("div.item"), "base-href.html", null).getFirst();

        assertThat(article.url()).isEqualTo("https://cdn.example.com/archive/2026/12/a.html");
        // 빈 href는 base 주소로 풀리므로 그 주소도 "페이지 자신"으로 넘긴다 (Normalizer가 비교)
        assertThat(article.pageUrls()).containsExactly(PAGE_URL, "https://cdn.example.com/archive/");
    }

    @ParameterizedTest(name = "[{index}] href=\"{0}\"")
    @CsvSource(textBlock = """
            '',     https://news.example.com/list/today
            '#',    https://news.example.com/list/today#
            '#top', https://news.example.com/list/today#top
            """)
    void emptyAndFragmentOnlyLinksResolveToPageItself(String href, String expected) {
        // jsoup은 브라우저처럼 빈 href와 "#"만 있는 href를 페이지 자신으로 푼다. 걸러 내는 것은 Normalizer(pageUrls와 비교)
        byte[] page = ("<ul><li><a href=\"" + href + "\">기사</a></li></ul>").getBytes(StandardCharsets.UTF_8);

        RawArticle article = adapt(itemOnly("li"), page, "text/html").getFirst();

        assertThat(article.url()).isEqualTo(expected);
        assertThat(article.pageUrls()).containsExactly(PAGE_URL);
    }

    @Test
    void relativeLinksUseFinalUrlAfterRedirect() {
        // 소스 URL(PAGE_URL)이 다른 호스트·경로로 리다이렉트됐다. 브라우저처럼 실제로 받은 페이지 주소를 기준으로 푼다.
        Source source = new Source("HTML 소스", SourceType.HTML, PAGE_URL, FULL, Instant.now());
        FetchResult fetched = new FetchResult(TestHttpServer.readResource("/pages/news-list.html"), null,
                CacheValidators.NONE, "https://www.news.example.com/v2/list/today");

        List<RawArticle> articles = adapter.adapt(source, fetched);

        assertThat(articles).extracting(RawArticle::url).containsExactly(
                "https://www.news.example.com/news/1",                // 루트 기준 상대 링크: 호스트가 바뀐다
                "https://other.example.org/story?id=2",               // 절대 링크는 그대로
                null,                                                 // 링크 없는 기사
                "https://www.news.example.com/v2/list/detail/4");     // 경로 기준 상대 링크: 경로도 바뀐다
        // 링크가 "페이지 자신"인지도 실제로 받은 주소로 본다
        assertThat(articles.getFirst().pageUrls()).containsExactly("https://www.news.example.com/v2/list/today");
    }

    @Test
    void baseHrefWinsOverFinalUrl() {
        Source source = new Source("HTML 소스", SourceType.HTML, PAGE_URL, itemOnly("div.item"), Instant.now());
        FetchResult fetched = new FetchResult(TestHttpServer.readResource("/pages/base-href.html"), null,
                CacheValidators.NONE, "https://www.news.example.com/v2/list/today");

        assertThat(adapter.adapt(source, fetched)).extracting(RawArticle::url)
                .containsExactly("https://cdn.example.com/archive/2026/12/a.html");
    }

    @Test
    void readsEucKrFromMetaCharset() {
        RawArticle article = adapt(itemOnly("div.item"), "euc-kr-meta.html", "text/html").getFirst();

        assertThat(article.title()).isEqualTo("한글 제목입니다");
    }

    @Test
    void readsEucKrFromContentTypeHeader() {
        RawArticle article = adapt(itemOnly("div.item"), "euc-kr-no-meta.html", "text/html; charset=EUC-KR").getFirst();

        assertThat(article.title()).isEqualTo("한글 제목입니다");
    }

    @Test
    void noMatchingItemsIsAFailure() {
        assertThatThrownBy(() -> adapt(itemOnly("div.no-such-list > li"), "news-list.html", null))
                .isInstanceOf(AdapterException.class)
                .hasMessageContaining("div.no-such-list > li");
    }

    @Test
    void takesAtMostMaxItems() {
        StringBuilder page = new StringBuilder("<ul>");
        for (int i = 0; i < HtmlAdapter.MAX_ITEMS + 50; i++) {
            page.append("<li><a href=\"/n/").append(i).append("\">기사 ").append(i).append("</a></li>");
        }
        page.append("</ul>");

        List<RawArticle> articles = adapt(itemOnly("li"), page.toString().getBytes(StandardCharsets.UTF_8), null);

        assertThat(articles).hasSize(HtmlAdapter.MAX_ITEMS);
        assertThat(articles.getLast().url()).isEqualTo("https://news.example.com/n/" + (HtmlAdapter.MAX_ITEMS - 1));
    }

    @Test
    void extractReportsMatchedCountBeyondMaxItems() {
        StringBuilder page = new StringBuilder("<ul>");
        for (int i = 0; i < HtmlAdapter.MAX_ITEMS + 50; i++) {
            page.append("<li><a href=\"/n/").append(i).append("\">기사 ").append(i).append("</a></li>");
        }
        page.append("</ul>");

        HtmlExtraction extraction = adapter.extract(PAGE_URL, itemOnly("li"),
                new FetchResult(page.toString().getBytes(StandardCharsets.UTF_8), null));

        // 미리보기가 "몇 개가 맞았고 그중 몇 개만 수집하는지" 알려 줄 수 있게, 맞은 수는 자르기 전 값
        assertThat(extraction.matchedCount()).isEqualTo(HtmlAdapter.MAX_ITEMS + 50);
        assertThat(extraction.articles()).hasSize(HtmlAdapter.MAX_ITEMS);
    }

    @Test
    void extractUsesGivenBaseUrlWithoutSource() {
        HtmlExtraction extraction = adapter.extract("https://other.example.net/a/b", FULL,
                new FetchResult(TestHttpServer.readResource("/pages/news-list.html"), null));

        assertThat(extraction.matchedCount()).isEqualTo(4);
        assertThat(extraction.articles()).extracting(RawArticle::url).containsExactly(
                "https://other.example.net/news/1", "https://other.example.org/story?id=2", null,
                "https://other.example.net/a/detail/4");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "text/html; charset=EUC-KR       | EUC-KR",
            "text/html;charset=utf-8         | UTF-8",
            "text/html                       | null",
            "text/html; charset=no-such-enc  | null",   // JVM이 모르는 charset → jsoup이 판단
            "not a content type              | null",
            "null                            | null",
    })
    void charsetFromContentType(String contentType, String expected) {
        assertThat(HtmlAdapter.charset(contentType)).isEqualTo(expected);
    }
}
