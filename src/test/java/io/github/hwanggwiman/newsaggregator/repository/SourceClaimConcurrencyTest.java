package io.github.hwanggwiman.newsaggregator.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 두 수집기가 동시에 선점할 때 FOR UPDATE SKIP LOCKED가 서로 다른 소스를 나눠 갖게 하는지 확인한다.
 * 두 트랜잭션이 실제로 겹쳐야 하므로 테스트 트랜잭션을 끄고, 끝나면 데이터를 직접 지운다.
 */
@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SourceClaimConcurrencyTest {

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    PlatformTransactionManager transactionManager;

    @AfterEach
    void cleanUp() {
        sourceRepository.deleteAllInBatch();
    }

    @Test
    void secondClaimerSkipsLockedRowsWithoutWaiting() throws Exception {
        for (String name : List.of("a", "b", "c")) {
            sourceRepository.save(new Source(name, SourceType.RSS, "https://example.com/" + name, Instant.now()));
        }
        Instant now = Instant.now().plusSeconds(60);
        CountDownLatch firstClaimed = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        // 수집기 1: 2개를 잠그고 트랜잭션을 끝내지 않은 채 붙잡고 있다.
        CompletableFuture<List<Long>> first = CompletableFuture.supplyAsync(() ->
                new TransactionTemplate(transactionManager).execute(status -> {
                    List<Long> ids = ids(sourceRepository.findDueForUpdate(now, 2));
                    firstClaimed.countDown();
                    await(releaseFirst);
                    return ids;
                }));
        assertThat(firstClaimed.await(10, TimeUnit.SECONDS)).isTrue();

        // 수집기 2: 잠긴 2개를 기다리지 않고 건너뛰어, 남은 1개만 바로 가져간다.
        long start = System.nanoTime();
        List<Long> second = new TransactionTemplate(transactionManager).execute(status ->
                ids(sourceRepository.findDueForUpdate(now, 10)));
        Duration secondTook = Duration.ofNanos(System.nanoTime() - start);

        releaseFirst.countDown();
        List<Long> firstIds = first.get(10, TimeUnit.SECONDS);

        assertThat(firstIds).hasSize(2);
        assertThat(second).hasSize(1).doesNotContainAnyElementsOf(firstIds);
        assertThat(secondTook).isLessThan(Duration.ofSeconds(2));
    }

    private static List<Long> ids(List<Source> sources) {
        return sources.stream().map(Source::getId).toList();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("대기 시간 초과");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
