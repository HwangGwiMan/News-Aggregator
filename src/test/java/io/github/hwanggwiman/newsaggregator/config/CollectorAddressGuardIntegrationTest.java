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

/**
 * 운영 기본값(내부 주소 금지)으로 앱을 띄워, 내부 주소 소스가 요청 없이 실패로 기록되는지 처음부터 끝까지 확인한다.
 * 다른 테스트는 테스트 서버(127.0.0.1) 때문에 내부 주소를 허용한다(build.gradle.kts). 여기서만 다시 끈다.
 * {@code @SpringBootTest}의 properties는 시스템 속성보다 우선한다.
 */
@SpringBootTest(properties = "collector.http.allow-private-addresses=false")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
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

    @AfterEach
    void tearDown() {
        server.close();
        robotsPolicy.clearCache();
        itemRepository.deleteAllInBatch();
        sourceRepository.deleteAllInBatch();
    }

    @Test
    void privateAddressSourcesFailWithoutSendingRequests() {
        Long rssId = sourceRepository.save(new Source("RSS", SourceType.RSS, server.url("/feed.xml"))).getId();
        Long htmlId = sourceRepository.save(new Source("HTML", SourceType.HTML, server.url("/list/today"),
                new HtmlSelectors("li.article", null, null, null, null, null))).getId();

        DispatchResult result = dispatcher.dispatchDue();

        assertThat(result).isEqualTo(new DispatchResult(2, 0, 2));
        assertThat(server.requestCount()).isZero();
        assertThat(itemRepository.count()).isZero();

        Source rss = sourceRepository.findById(rssId).orElseThrow();
        assertThat(rss.getConsecutiveFailures()).isEqualTo(1);
        assertThat(rss.getLastError()).contains("FetchException").contains("내부 주소라 요청하지 않음");

        // HTML은 robots.txt를 먼저 확인하므로 거기서 막힌다: "가져올 수 없음" = 전부 금지
        Source html = sourceRepository.findById(htmlId).orElseThrow();
        assertThat(html.getConsecutiveFailures()).isEqualTo(1);
        assertThat(html.getLastError()).contains("RobotsDisallowedException").contains("내부 주소라 요청하지 않음");
    }

    /** 미리보기는 가져온 내용을 바로 돌려주므로, 막지 않으면 내부망을 읽는 통로가 된다. */
    @Test
    void htmlPreviewOfPrivateAddressIsUnprocessableWithoutSendingRequests() {
        MvcTestResult result = mvc.post().uri("/api/sources/html-preview").contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\": \"" + server.url("/list/today") + "\", \"html\": {\"itemSelector\": \"li\"}}")
                .exchange();

        // 상대 사이트의 실패(502)가 아니라 URL을 고쳐야 하는 경우(422). robots.txt 확인에서 먼저 막힌다.
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("내부 주소라 요청하지 않음");
        assertThat(server.requestCount()).isZero();
    }
}
