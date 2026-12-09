package io.github.hwanggwiman.newsaggregator.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.dispatcher.DispatchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.dispatcher.Dispatcher;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.HttpRobotsPolicy;
import io.github.hwanggwiman.newsaggregator.support.LoggedInMockMvc;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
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
import java.time.Instant;

/**
 * 운영 기본값(내부 주소 금지)으로 앱을 띄워, 내부 주소 소스가 요청 없이 실패로 기록되는지 처음부터 끝까지 확인한다.
 * 다른 테스트는 테스트 서버(127.0.0.1) 때문에 내부 주소를 허용한다(build.gradle.kts). 여기서만 다시 끈다.
 * {@code @SpringBootTest}의 properties는 시스템 속성보다 우선한다.
 */
@SpringBootTest(properties = "collector.http.allow-private-addresses=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, LoggedInMockMvc.class})
class CollectorAddressGuardIntegrationTest {

    @Autowired
    Dispatcher dispatcher;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    HttpRobotsPolicy robotsPolicy;

    @Autowired
    MockMvcTester mvc;

    private final TestHttpServer server = new TestHttpServer()
            .respondWithResource("/feed.xml", "application/rss+xml", "/feeds/collector-feed.xml")
            .respondWithResource("/list/today", "text/html; charset=UTF-8", "/pages/news-list.html")
            .respond("/robots.txt", 200, "text/plain", new byte[0]);

    /**
     * 호스트를 이름(localhost)으로 쓴 주소. 테스트 서버 주소(127.0.0.1)를 그대로 쓰면 호스트와 풀린 주소가 같아서
     * "응답에 풀린 주소가 없음"을 확인할 수 없다.
     */
    private String localhostUrl(String path) {
        return server.url(path).replace("127.0.0.1", "localhost");
    }

    /** 오류 메시지에 호스트 이름은 있고, 그 이름이 풀린 loopback 주소(IPv4/IPv6)는 없다. */
    private static void assertNoResolvedAddress(String message) {
        assertThat(message).contains("localhost")
                .doesNotContain("127.0.0.1").doesNotContain("0:0:0:0:0:0:0:1").doesNotContain("::1");
    }

    @AfterEach
    void tearDown() {
        server.close();
        robotsPolicy.clearCache();
        itemRepository.deleteAllInBatch();
        sourceRepository.deleteAllInBatch();
    }

    @Test
    void privateAddressSourcesFailWithoutSendingRequests() {
        Long rssId = sourceRepository.save(new Source("RSS", SourceType.RSS, localhostUrl("/feed.xml"), Instant.now())).getId();
        Long htmlId = sourceRepository.save(new Source("HTML", SourceType.HTML, localhostUrl("/list/today"),
                new HtmlSelectors("li.article", null, null, null, null, null), Instant.now())).getId();

        DispatchResult result = dispatcher.dispatchDue();

        assertThat(result).isEqualTo(new DispatchResult(2, 0, 2));
        assertThat(server.requestCount()).isZero();
        assertThat(itemRepository.count()).isZero();

        Source rss = sourceRepository.findById(rssId).orElseThrow();
        assertThat(rss.getConsecutiveFailures()).isEqualTo(1);
        assertThat(rss.getLastError()).startsWith("가져오기 실패").contains("내부 주소라 요청하지 않음");
        // last_error는 GET /api/sources로 누구에게나 보인다
        assertNoResolvedAddress(rss.getLastError());

        // HTML은 robots.txt를 먼저 확인하므로 거기서 막힌다: "가져올 수 없음" = 전부 금지
        Source html = sourceRepository.findById(htmlId).orElseThrow();
        assertThat(html.getConsecutiveFailures()).isEqualTo(1);
        assertThat(html.getLastError()).startsWith("robots.txt를 가져올 수 없어").contains("내부 주소라 요청하지 않음");
        assertNoResolvedAddress(html.getLastError());
    }

    /** 미리보기는 가져온 내용을 바로 돌려주므로, 막지 않으면 내부망을 읽는 통로가 된다. */
    @Test
    void htmlPreviewOfPrivateAddressIsUnprocessableWithoutSendingRequests() {
        MvcTestResult result = mvc.post().uri("/api/sources/html-preview").contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\": \"" + localhostUrl("/list/today") + "\", \"html\": {\"itemSelector\": \"li\"}}")
                .exchange();

        // 상대 사이트의 실패(502)가 아니라 URL을 고쳐야 하는 경우(422). robots.txt 확인에서 먼저 막힌다.
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("내부 주소라 요청하지 않음")
                .satisfies(CollectorAddressGuardIntegrationTest::assertNoResolvedAddress);
        assertThat(server.requestCount()).isZero();
    }
}
