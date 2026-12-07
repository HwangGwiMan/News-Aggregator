package io.github.hwanggwiman.newsaggregator.service.source;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.CollectSettings;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.dispatcher.SourceScheduleService;
import io.github.hwanggwiman.newsaggregator.support.LockWaits;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * API 수정과 Dispatcher 결과 기록이 같은 소스를 동시에 고쳐도, 어느 쪽 변경도 사라지지 않는지(lost update 방지) 확인한다.
 *
 * <p>한쪽 트랜잭션을 열어 둔 채로 다른 쪽을 실행하고, 다른 쪽이 잠금을 기다리는 것을 확인한 뒤 먼저 쪽을 커밋한다.
 * 두 쪽 모두 행을 FOR UPDATE로 읽기 때문에, 나중 쪽은 먼저 쪽이 커밋한 값을 읽고 그 위에 자기 변경을 더한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SourceConcurrentUpdateTest {

    private static final String URL = "https://example.com/rss";

    @Autowired
    SourceService sourceService;

    @Autowired
    SourceScheduleService scheduleService;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    private Long id;

    @BeforeEach
    void setUp() {
        id = sourceService.create(new SourceCreateRequest("원래 이름", SourceType.RSS, URL, null, null, null)).id();
    }

    @AfterEach
    void cleanUp() {
        sourceRepository.deleteAllInBatch();
    }

    /** action을 트랜잭션 안에서 실행하고, release가 올 때까지 커밋하지 않고 잡아 둔다. */
    private CompletableFuture<Void> holdInTransaction(Runnable action, CountDownLatch done, CountDownLatch release) {
        return CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    action.run();
                    done.countDown();
                    LockWaits.await(release);
                }));
    }

    @Test
    void dispatcherRecordWaitsForApiUpdate() throws Exception {
        CountDownLatch updated = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> api = holdInTransaction(
                () -> sourceService.update(id, new SourceUpdateRequest("새 이름", null, null, null, null, null)), updated, release);
        LockWaits.await(updated);

        CompletableFuture<Void> dispatcher = CompletableFuture.runAsync(
                () -> scheduleService.recordFailure(id, new CollectSettings(URL, null), Instant.now(), "HTTP 500"));
        LockWaits.awaitBlockedOnLock(jdbcTemplate);
        release.countDown();
        api.get(10, TimeUnit.SECONDS);
        dispatcher.get(10, TimeUnit.SECONDS);

        Source source = sourceRepository.findById(id).orElseThrow();
        assertThat(source.getName()).isEqualTo("새 이름");          // API의 변경
        assertThat(source.getConsecutiveFailures()).isEqualTo(1);  // Dispatcher의 변경
    }

    @Test
    void apiUpdateWaitsForDispatcherRecord() throws Exception {
        CountDownLatch recorded = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> dispatcher = holdInTransaction(
                () -> scheduleService.recordFailure(id, new CollectSettings(URL, null), Instant.now(), "HTTP 500"), recorded, release);
        LockWaits.await(recorded);

        CompletableFuture<Void> api = CompletableFuture.runAsync(
                () -> sourceService.update(id, new SourceUpdateRequest("새 이름", null, null, null, null, null)));
        LockWaits.awaitBlockedOnLock(jdbcTemplate);
        release.countDown();
        dispatcher.get(10, TimeUnit.SECONDS);
        api.get(10, TimeUnit.SECONDS);

        Source source = sourceRepository.findById(id).orElseThrow();
        assertThat(source.getName()).isEqualTo("새 이름");
        assertThat(source.getConsecutiveFailures()).isEqualTo(1);
    }

    @Test
    void labelChangeWaitsForDispatcherRecordAndKeepsIt() throws Exception {
        // 라벨만 바꿔도 수정 시각을 갱신하려고 source 행 전체를 UPDATE한다(BaseTimeEntity.touch).
        // 잠그지 않으면 Dispatcher가 먼저 커밋한 실패 기록을 옛 값으로 덮는다.
        CountDownLatch recorded = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> dispatcher = holdInTransaction(
                () -> scheduleService.recordFailure(id, new CollectSettings(URL, null), Instant.now(), "HTTP 500"), recorded, release);
        LockWaits.await(recorded);

        CompletableFuture<Void> api = CompletableFuture.runAsync(() -> sourceService.update(id,
                new SourceUpdateRequest(null, null, null, null, null, java.util.List.of("경제"))));
        LockWaits.awaitBlockedOnLock(jdbcTemplate);
        release.countDown();
        dispatcher.get(10, TimeUnit.SECONDS);
        api.get(10, TimeUnit.SECONDS);

        assertThat(sourceService.find(id).labels()).containsExactly("경제");
        Source source = sourceRepository.findById(id).orElseThrow();
        assertThat(source.getConsecutiveFailures()).isEqualTo(1);
        assertThat(source.getLastError()).isEqualTo("HTTP 500");
    }
}
