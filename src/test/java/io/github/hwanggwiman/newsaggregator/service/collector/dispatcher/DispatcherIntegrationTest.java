package io.github.hwanggwiman.newsaggregator.service.collector.dispatcher;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.CollectorSchedulerConfig;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

/**
 * 테스트 서버(정상 피드 / 404)와 Testcontainers PostgreSQL로 Dispatcher 한 번 실행을 처음부터 끝까지 확인한다.
 * 스케줄러는 꺼져 있으므로(build.gradle.kts) dispatchDue()를 직접 부른다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DispatcherIntegrationTest {

    @Autowired
    Dispatcher dispatcher;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    ApplicationContext context;

    private final TestHttpServer server = new TestHttpServer()
            .respondWithResource("/feed.xml", "application/rss+xml", "/feeds/collector-feed.xml")
            .respond("/gone.xml", 404, "text/plain", new byte[0]);

    @AfterEach
    void tearDown() {
        server.close();
        itemRepository.deleteAllInBatch();
        sourceRepository.deleteAllInBatch();
    }

    private Source save(String name, SourceType type, String url) {
        return sourceRepository.save(new Source(name, type, url));
    }

    @Test
    void schedulerIsDisabledInTests() {
        assertThat(context.getBeansOfType(CollectorSchedulerConfig.class)).isEmpty();
    }

    @Test
    void collectsDueSourcesAndRecordsResults() {
        Long okId = save("정상", SourceType.RSS, server.url("/feed.xml")).getId();
        Long goneId = save("404", SourceType.RSS, server.url("/gone.xml")).getId();
        // 아직 Adapter가 없는 유형: 예상 못 한 오류도 실패로 기록되고 다른 소스 수집은 계속돼야 한다.
        Long htmlId = save("HTML", SourceType.HTML, server.url("/page.html")).getId();
        Source disabled = save("꺼짐", SourceType.RSS, server.url("/feed.xml?disabled"));
        disabled.disable();
        sourceRepository.save(disabled);

        Instant before = Instant.now();
        DispatchResult result = dispatcher.dispatchDue();
        Instant after = Instant.now();

        assertThat(result).isEqualTo(new DispatchResult(3, 1, 2));
        assertThat(itemRepository.count()).isEqualTo(2);

        Source ok = sourceRepository.findById(okId).orElseThrow();
        assertThat(ok.getConsecutiveFailures()).isZero();
        assertThat(ok.getLastError()).isNull();
        assertThat(ok.getLastFetchedAt()).isBetween(before, after);
        assertThat(ok.getNextFetchAt()).isBetween(before.plus(minutes(30)), after.plus(minutes(30)));

        Source gone = sourceRepository.findById(goneId).orElseThrow();
        assertThat(gone.getConsecutiveFailures()).isEqualTo(1);
        assertThat(gone.getLastError()).contains("FetchException").contains("HTTP 404");
        // 실패 1회: 주기(30분) × 2
        assertThat(gone.getNextFetchAt()).isBetween(before.plus(minutes(60)), after.plus(minutes(60)));

        Source html = sourceRepository.findById(htmlId).orElseThrow();
        assertThat(html.getConsecutiveFailures()).isEqualTo(1);
        assertThat(html.getLastError()).contains("지원하지 않는 소스 유형");
    }

    @Test
    void sourcesAreNotCollectedAgainUntilNextFetchTime() {
        save("정상", SourceType.RSS, server.url("/feed.xml"));
        dispatcher.dispatchDue();

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(0, 0, 0));
    }

    private static Duration minutes(long minutes) {
        return Duration.ofMinutes(minutes);
    }
}
