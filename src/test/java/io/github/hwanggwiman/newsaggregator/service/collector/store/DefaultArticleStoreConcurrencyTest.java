package io.github.hwanggwiman.newsaggregator.service.collector.store;

import static io.github.hwanggwiman.newsaggregator.service.collector.store.DefaultArticleStoreTest.article;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.ClockConfig;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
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
 * 두 수집기가 같은 기사를 동시에 저장하는 상황을 재현한다.
 *
 * <p>@DataJpaTest는 테스트마다 트랜잭션을 열고 롤백하지만, 여기서는 두 스레드가 각자 트랜잭션을
 * 커밋해야 하므로 테스트 트랜잭션을 끄고(NOT_SUPPORTED) 끝나면 직접 데이터를 지운다.
 */
@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class, ClockConfig.class, DefaultArticleStore.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DefaultArticleStoreConcurrencyTest {

    @Autowired
    ArticleStore store;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    PlatformTransactionManager transactionManager;

    @AfterEach
    void cleanUp() {
        itemRepository.deleteAllInBatch();
        sourceRepository.deleteAllInBatch();
    }

    @Test
    void concurrentInsertOfSameArticleSavesOnceWithoutError() throws Exception {
        Source rss = sourceRepository.save(new Source("RSS 소스", SourceType.RSS, "https://example.com/rss", Instant.now()));
        Source api = sourceRepository.save(new Source("API 소스", SourceType.API, "https://example.com/api", Instant.now()));
        CountDownLatch firstInserted = new CountDownLatch(1);

        // 수집기 1: 저장한 뒤 커밋하지 않고 잠시 붙잡고 있는다.
        CompletableFuture<SaveResult> first = CompletableFuture.supplyAsync(() ->
                new TransactionTemplate(transactionManager).execute(status -> {
                    SaveResult result = store.saveAll(rss, List.of(article("a", "제목")));
                    firstInserted.countDown();
                    sleep(Duration.ofMillis(500));
                    return result;
                }));

        // 수집기 2: 수집기 1이 저장했지만 아직 커밋하지 않은 시점에 같은 기사를 저장한다.
        assertThat(firstInserted.await(10, TimeUnit.SECONDS)).isTrue();
        long start = System.nanoTime();
        CompletableFuture<SaveResult> second = CompletableFuture.supplyAsync(() ->
                store.saveAll(api, List.of(article("a", "제목"))));

        SaveResult firstResult = first.get(10, TimeUnit.SECONDS);
        SaveResult secondResult = second.get(10, TimeUnit.SECONDS);
        Duration secondWaited = Duration.ofNanos(System.nanoTime() - start);

        // 예외 없이, 한쪽만 저장된다.
        assertThat(firstResult).isEqualTo(new SaveResult(1, 0));
        assertThat(secondResult).isEqualTo(new SaveResult(0, 1));
        assertThat(itemRepository.count()).isEqualTo(1);
        // 수집기 2는 수집기 1의 커밋을 DB에서 기다린 뒤 "중복"으로 판정됐다.
        assertThat(secondWaited).isGreaterThan(Duration.ofMillis(200));
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
