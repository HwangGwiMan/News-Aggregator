package io.github.hwanggwiman.newsaggregator.service.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.HttpRobotsPolicy;
import io.github.hwanggwiman.newsaggregator.support.LoggedInMockMvc;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 처음부터 끝까지: POST /api/sources/html-preview → robots.txt → 테스트 서버의 가짜 목록 페이지 → HtmlAdapter → Normalizer.
 * 실제 빈 구성(RestClient, robots.txt 확인, Normalizer)과 ApiExceptionHandler의 상태 코드를 함께 확인하고,
 * 미리보기가 DB에 아무것도 남기지 않는지 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, LoggedInMockMvc.class})
class HtmlPreviewIntegrationTest {

    private static final String FULL_SELECTORS = """
            {"itemSelector": "ul.news > li", "linkSelector": "a.headline", "summarySelector": "p.lead",
             "publishedAtSelector": "time", "timeZone": "Asia/Seoul"}
            """;

    @Autowired
    MockMvcTester mvc;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    HttpRobotsPolicy robotsPolicy;

    /** 목록 페이지가 받은 요청 수. robots.txt가 금지하면 페이지는 요청하지 않아야 한다. */
    private final AtomicInteger pageRequests = new AtomicInteger();

    private final TestHttpServer server = new TestHttpServer()
            .respond("/robots.txt", 404, "text/plain", new byte[0])
            .handle("/list/today", exchange -> {
                pageRequests.incrementAndGet();
                TestHttpServer.send(exchange, 200, "text/html; charset=UTF-8",
                        TestHttpServer.readResource("/pages/news-list.html"));
            });

    @AfterEach
    void tearDown() {
        server.close();
        // 테스트 서버 포트가 재사용되면 이전 테스트의 robots.txt 결과가 남을 수 있다.
        robotsPolicy.clearCache();
    }

    private MvcTestResult preview(String url, String selectorsJson) {
        return mvc.post().uri("/api/sources/html-preview").contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\": \"" + url + "\", \"html\": " + selectorsJson + "}")
                .exchange();
    }

    private static void assertProblem(MvcTestResult result, HttpStatus status) {
        assertThat(result).hasStatus(status).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void showsNormalizedArticlesAndSkippedOnesWithoutSaving() {
        MvcTestResult result = preview(server.url("/list/today"), FULL_SELECTORS);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {"finalUrl": null, "matchedCount": 4, "maxItems": 200, "articleCount": 3, "skippedCount": 1,
                 "skipped": [{"position": 3, "url": null, "reason": "URL 오류 (비어 있음)"}]}
                """);
        // Normalizer를 거친 "저장될 모습": 엔티티 변환, 태그 제거, 상대 링크는 페이지 주소 기준 절대 URL
        assertThat(result).bodyJson().extractingPath("$.articles[0]").isEqualTo(Map.of(
                "position", 1,
                "title", "첫 번째 & 기사",
                "url", server.url("/news/1"),
                "summary", "첫 기사 요약",
                "publishedAt", "2026-12-04T01:00:00Z"));
        assertThat(result).bodyJson().extractingPath("$.articles[*].position").asArray().containsExactly(1, 2, 4);
        assertThat(result).bodyJson().extractingPath("$.articles[2].url").isEqualTo(server.url("/list/detail/4"));
        // "3시간 전"은 읽지 않는다
        assertThat(result).bodyJson().extractingPath("$.articles[2].publishedAt").isNull();

        assertThat(itemRepository.count()).isZero();
        assertThat(sourceRepository.count()).isZero();
    }

    @Test
    void redirectedPageReportsFinalUrlAndResolvesLinksAgainstIt() {
        server.handle("/old/home", exchange -> {
            exchange.getResponseHeaders().set("Location", server.url("/list/today"));
            TestHttpServer.send(exchange, 301, null, new byte[0]);
        });

        MvcTestResult result = preview(server.url("/old/home").replace("127.0.0.1", "localhost"), FULL_SELECTORS);

        assertThat(result).hasStatus(HttpStatus.OK);
        // 화면이 "이 주소는 다른 곳으로 이동함"을 안내할 수 있게. 링크도 실제 수집과 같이 이 주소 기준
        assertThat(result).bodyJson().extractingPath("$.finalUrl").isEqualTo(server.url("/list/today"));
        assertThat(result).bodyJson().extractingPath("$.articles[*].url").asArray().containsExactly(
                server.url("/news/1"), "https://other.example.org/story?id=2", server.url("/list/detail/4"));
    }

    @Test
    void linksToListPageItselfAreSkippedAgainstReceivedUrl() {
        // 자바스크립트로 여는 링크(href="#" onclick=...)를 쓰는 사이트. 리다이렉트된 뒤의 주소가 "페이지 자신"이다.
        server.respond("/self-links", 200, "text/html; charset=UTF-8", """
                <ul>
                  <li><a href="">빈 링크</a></li>
                  <li><a href="#" onclick="open(1)">샵 링크</a></li>
                  <li><a href="#top">위로</a></li>
                  <li><a href="?page=2">다음 쪽</a></li>
                  <li><a href="/news/9">진짜 기사</a></li>
                </ul>
                """.getBytes(StandardCharsets.UTF_8));
        server.handle("/old/self", exchange -> {
            exchange.getResponseHeaders().set("Location", server.url("/self-links?x=1"));
            TestHttpServer.send(exchange, 301, null, new byte[0]);
        });

        MvcTestResult result = preview(server.url("/old/self").replace("127.0.0.1", "localhost"),
                "{\"itemSelector\": \"li\"}");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.skipped[*].position").asArray().containsExactly(1, 2, 3);
        assertThat(result).bodyJson().extractingPath("$.skipped[*].reason").asArray()
                .containsOnly("링크가 목록 페이지 자신을 가리킴");
        assertThat(result).bodyJson().extractingPath("$.articles[*].url").asArray().containsExactly(
                server.url("/self-links?page=2"), server.url("/news/9"));
    }

    @Test
    void returnsOnlyFirstSamplesButCountsAll() {
        StringBuilder page = new StringBuilder("<ul>");
        for (int i = 1; i <= 25; i++) {
            page.append("<li><a href=\"/n/").append(i).append("\">기사 ").append(i).append("</a></li>");
            page.append("<li><span>링크 없음 ").append(i).append("</span></li>");
        }
        page.append("</ul>");
        server.respond("/big", 200, "text/html; charset=UTF-8", page.toString().getBytes(StandardCharsets.UTF_8));

        MvcTestResult result = preview(server.url("/big"), "{\"itemSelector\": \"li\"}");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.matchedCount").isEqualTo(50);
        assertThat(result).bodyJson().extractingPath("$.articleCount").isEqualTo(25);
        assertThat(result).bodyJson().extractingPath("$.articles").asArray().hasSize(20);
        assertThat(result).bodyJson().extractingPath("$.skippedCount").isEqualTo(25);
        assertThat(result).bodyJson().extractingPath("$.skipped").asArray().hasSize(20);
        // 위치는 맞은 요소 전체에서의 순서 (기사와 링크 없는 요소가 번갈아 나옴)
        assertThat(result).bodyJson().extractingPath("$.articles[1].position").isEqualTo(3);
        assertThat(result).bodyJson().extractingPath("$.skipped[1].position").isEqualTo(4);
    }

    @Test
    void noMatchingItemsIsUnprocessable() {
        MvcTestResult result = preview(server.url("/list/today"), "{\"itemSelector\": \"div.no-such-list > li\"}");

        assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("div.no-such-list > li");
    }

    @Test
    void pageErrorIsBadGateway() {
        server.respond("/gone", 404, "text/html", "없음".getBytes(StandardCharsets.UTF_8));

        MvcTestResult result = preview(server.url("/gone"), FULL_SELECTORS);

        assertProblem(result, HttpStatus.BAD_GATEWAY);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("HTTP 404");
    }

    @Test
    void robotsTxtServerErrorIsBadGatewayWithoutRequestingPage() {
        try (TestHttpServer failing = new TestHttpServer()
                .respond("/robots.txt", 503, "text/plain", new byte[0])
                .handle("/list/today", exchange -> {
                    pageRequests.incrementAndGet();
                    TestHttpServer.send(exchange, 200, "text/html", new byte[0]);
                })) {

            MvcTestResult result = preview(failing.url("/list/today"), FULL_SELECTORS);

            // 수집기에게는 "전부 금지"(RFC 9309)지만, 사용자에게는 입력 문제가 아니라 상대 사이트 문제다
            assertProblem(result, HttpStatus.BAD_GATEWAY);
            assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("HTTP 503");
            assertThat(pageRequests).hasValue(0);
        }
    }

    @Test
    void robotsDisallowedIsUnprocessableWithoutRequestingPage() {
        try (TestHttpServer strict = new TestHttpServer()
                .respond("/robots.txt", 200, "text/plain",
                        "User-agent: *\nDisallow: /list/\n".getBytes(StandardCharsets.UTF_8))
                .handle("/list/today", exchange -> {
                    pageRequests.incrementAndGet();
                    TestHttpServer.send(exchange, 200, "text/html", new byte[0]);
                })) {

            MvcTestResult result = preview(strict.url("/list/today"), FULL_SELECTORS);

            assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT);
            assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("robots.txt");
            assertThat(pageRequests).hasValue(0);
        }
    }

    @Test
    void redirectToPathDisallowedByRobotsTxtIsUnprocessableWithoutRequestingIt() {
        // 입력한 주소(/old/home)는 허용이지만, 옮겨 간 /list/today는 robots.txt가 금지
        try (TestHttpServer strict = new TestHttpServer()
                .respond("/robots.txt", 200, "text/plain",
                        "User-agent: *\nDisallow: /list/\n".getBytes(StandardCharsets.UTF_8))
                .handle("/list/today", exchange -> {
                    pageRequests.incrementAndGet();
                    TestHttpServer.send(exchange, 200, "text/html", new byte[0]);
                })) {
            strict.handle("/old/home", exchange -> {
                exchange.getResponseHeaders().set("Location", strict.url("/list/today"));
                TestHttpServer.send(exchange, 301, null, new byte[0]);
            });

            MvcTestResult result = preview(strict.url("/old/home"), FULL_SELECTORS);

            assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT);
            // 입력한 /old/home이 아니라 옮겨 간 /list/today가 막혔다는 것을 알 수 있게
            assertThat(result).bodyJson().extractingPath("$.detail").asString()
                    .contains("리다이렉트된 주소(" + strict.url("/list/today") + ")")
                    .contains(strict.url("/robots.txt"));
            assertThat(pageRequests).hasValue(0);
        }
    }

    @Test
    void unreachablePageIsBadGatewayWithShortReason() {
        // 닫힌 서버의 주소: robots.txt 요청부터 연결할 수 없다
        String url;
        try (TestHttpServer closed = new TestHttpServer()) {
            url = closed.url("/list/today");
        }

        MvcTestResult result = preview(url, FULL_SELECTORS);

        // 화면에 그대로 보이는 detail에 RestClient의 영어 문구와 ConnectException의 "null"이 없어야 한다
        assertProblem(result, HttpStatus.BAD_GATEWAY);
        assertThat(result).bodyJson().extractingPath("$.detail").asString()
                .endsWith("): 연결할 수 없음")
                .doesNotContain("I/O error");
    }
}
