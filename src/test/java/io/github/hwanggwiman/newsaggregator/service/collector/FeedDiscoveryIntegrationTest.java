package io.github.hwanggwiman.newsaggregator.service.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.HttpRobotsPolicy;
import io.github.hwanggwiman.newsaggregator.support.LoggedInMockMvc;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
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
 * 처음부터 끝까지: POST /api/sources/feed-discovery → robots.txt → 테스트 서버의 가짜 사이트 → FeedLinkExtractor
 * → 이미 등록된 소스 조회. 실제 빈 구성과 ApiExceptionHandler의 상태 코드를 함께 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, LoggedInMockMvc.class})
class FeedDiscoveryIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    HttpRobotsPolicy robotsPolicy;

    /** 사이트 첫 페이지가 받은 요청 수. robots.txt가 금지하면 페이지는 요청하지 않아야 한다. */
    private final AtomicInteger pageRequests = new AtomicInteger();

    /** robots.txt 내용. null이면 404(= 전부 허용). 테스트 서버는 같은 경로를 두 번 등록할 수 없어 값만 바꾼다. */
    private volatile String robotsTxt;

    private final TestHttpServer server = new TestHttpServer()
            .handle("/robots.txt", exchange -> {
                String robots = robotsTxt;
                if (robots == null) {
                    TestHttpServer.send(exchange, 404, "text/plain", new byte[0]);
                } else {
                    TestHttpServer.send(exchange, 200, "text/plain", robots.getBytes(StandardCharsets.UTF_8));
                }
            })
            .handle("/home", exchange -> {
                pageRequests.incrementAndGet();
                TestHttpServer.send(exchange, 200, "text/html; charset=UTF-8", """
                        <html><head>
                          <link rel="alternate" type="application/rss+xml" title="전체 기사" href="/rss/all.xml">
                          <link rel="alternate" type="application/atom+xml" title="경제" href="atom/economy.xml">
                        </head><body></body></html>
                        """.getBytes(StandardCharsets.UTF_8));
            })
            .respondWithResource("/feed.xml", "application/rss+xml", "/feeds/rss2.xml")
            .respond("/logo.png", 200, "image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G'})
            .respond("/gone", 404, "text/plain", new byte[0]);

    @AfterEach
    void tearDown() {
        server.close();
        robotsPolicy.clearCache();
        sourceRepository.deleteAllInBatch();
    }

    private MvcTestResult discover(String url) {
        return mvc.post().uri("/api/sources/feed-discovery").contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\": \"" + url + "\"}")
                .exchange();
    }

    private static void assertProblem(MvcTestResult result, HttpStatus status) {
        assertThat(result).hasStatus(status).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void findsFeedLinksAndMarksRegisteredOnes() {
        Long registeredId = sourceRepository.save(new Source("이미 등록", SourceType.RSS,
                server.url("/atom/economy.xml"), Instant.now())).getId();

        MvcTestResult result = discover(server.url("/home"));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"finalUrl": null, "feeds": [
                  {"url": "%s", "title": "전체 기사", "type": "RSS", "registeredSourceId": null},
                  {"url": "%s", "title": "경제", "type": "ATOM", "registeredSourceId": %d}
                ]}
                """.formatted(server.url("/rss/all.xml"), server.url("/atom/economy.xml"), registeredId));
    }

    @Test
    void redirectedPageReportsFinalUrlAndResolvesLinksAgainstIt() {
        server.handle("/old", exchange -> {
            exchange.getResponseHeaders().set("Location", server.url("/home"));
            TestHttpServer.send(exchange, 301, null, new byte[0]);
        });

        // 처음 주소와 옮겨 간 주소가 다르게 보이도록 호스트 이름을 바꿔 요청한다
        MvcTestResult result = discover(server.url("/old").replace("127.0.0.1", "localhost"));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.finalUrl").isEqualTo(server.url("/home"));
        assertThat(result).bodyJson().extractingPath("$.feeds[*].url").asArray()
                .containsExactly(server.url("/rss/all.xml"), server.url("/atom/economy.xml"));
    }

    @Test
    void feedUrlItselfIsTheOnlyCandidate() {
        MvcTestResult result = discover(" " + server.url("/feed.xml") + " ");

        assertThat(result).hasStatus(HttpStatus.OK);
        // 등록과 같이 앞뒤 공백을 지운 주소
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"finalUrl": null, "feeds": [
                  {"url": "%s", "title": "테스트 뉴스", "type": "RSS", "registeredSourceId": null}]}
                """.formatted(server.url("/feed.xml")));
    }

    @Test
    void pageWithoutFeedLinksIsEmptyList() {
        server.respond("/plain", 200, "text/html", "<p>피드 없음</p>".getBytes(StandardCharsets.UTF_8));

        MvcTestResult result = discover(server.url("/plain"));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().isStrictlyEqualTo("{\"finalUrl\": null, \"feeds\": []}");
    }

    @Test
    void neitherFeedNorHtmlIsUnprocessable() {
        MvcTestResult result = discover(server.url("/logo.png"));

        assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("image/png");
    }

    @Test
    void robotsDisallowedIsUnprocessableWithoutRequestingPage() {
        robotsTxt = "User-agent: *\nDisallow: /home\n";

        assertProblem(discover(server.url("/home")), HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(pageRequests).hasValue(0);
    }

    @Test
    void fetchFailureIsBadGateway() {
        MvcTestResult result = discover(server.url("/gone"));

        assertProblem(result, HttpStatus.BAD_GATEWAY);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("HTTP 404");
    }
}
