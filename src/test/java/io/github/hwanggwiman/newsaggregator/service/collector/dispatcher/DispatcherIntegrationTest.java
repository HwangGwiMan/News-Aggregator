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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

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

    @Autowired
    JdbcTemplate jdbcTemplate;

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

    /** 다음 수집 시각을 지나간 것으로 바꿔, 주기를 기다리지 않고 다시 수집 대상이 되게 한다. */
    private void makeDue(Long sourceId) {
        jdbcTemplate.update("update source set next_fetch_at = now() - interval '1 minute' where id = ?", sourceId);
    }

    @Test
    void unchangedFeedIsSkippedWith304() {
        String etag = "\"v1\"";
        String lastModified = "Wed, 02 Dec 2026 10:00:00 GMT";
        byte[] feed = TestHttpServer.readResource("/feeds/collector-feed.xml");
        List<Integer> statuses = new CopyOnWriteArrayList<>();
        // ETag가 같으면 304, 아니면 200 + ETag/Last-Modified를 주는 서버
        server.handle("/etag.xml", exchange -> {
            if (etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                statuses.add(304);
                TestHttpServer.send(exchange, 304, null, new byte[0]);
            } else {
                statuses.add(200);
                exchange.getResponseHeaders().set("ETag", etag);
                exchange.getResponseHeaders().set("Last-Modified", lastModified);
                TestHttpServer.send(exchange, 200, "application/rss+xml", feed);
            }
        });
        Long id = save("ETag", SourceType.RSS, server.url("/etag.xml")).getId();

        // 1회차: 200을 받아 기사를 저장하고, 조건부 요청 값을 기록한다.
        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
        Source afterFirst = sourceRepository.findById(id).orElseThrow();
        assertThat(afterFirst.getEtag()).isEqualTo(etag);
        assertThat(afterFirst.getLastModified()).isEqualTo(lastModified);
        assertThat(itemRepository.count()).isEqualTo(2);

        // 2회차: 같은 ETag를 보내 304를 받는다. 성공으로 기록하고, 값과 기사는 그대로.
        makeDue(id);
        Instant before = Instant.now();
        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
        Instant after = Instant.now();

        assertThat(statuses).containsExactly(200, 304);
        assertThat(itemRepository.count()).isEqualTo(2);
        Source afterSecond = sourceRepository.findById(id).orElseThrow();
        assertThat(afterSecond.getEtag()).isEqualTo(etag);
        assertThat(afterSecond.getLastModified()).isEqualTo(lastModified);
        assertThat(afterSecond.getConsecutiveFailures()).isZero();
        assertThat(afterSecond.getNextFetchAt()).isBetween(before.plus(minutes(30)), after.plus(minutes(30)));
    }

    @Test
    void storedValidatorsAreClearedWhenServerStopsSendingThem() {
        Source source = new Source("정상", SourceType.RSS, server.url("/feed.xml"));
        source.updateCacheValidators("\"stale\"", "Mon, 01 Jan 2024 00:00:00 GMT");
        Long id = sourceRepository.save(source).getId();

        // /feed.xml은 조건부 요청을 모르는 서버: 항상 200, ETag/Last-Modified 없음
        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));

        Source reloaded = sourceRepository.findById(id).orElseThrow();
        assertThat(reloaded.getEtag()).isNull();
        assertThat(reloaded.getLastModified()).isNull();
    }

    @Test
    void failureKeepsStoredValidators() {
        Source source = new Source("404", SourceType.RSS, server.url("/gone.xml"));
        source.updateCacheValidators("\"v1\"", null);
        Long id = sourceRepository.save(source).getId();

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));

        assertThat(sourceRepository.findById(id).orElseThrow().getEtag()).isEqualTo("\"v1\"");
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
