package io.github.hwanggwiman.newsaggregator.support;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 동시성 테스트용 도우미. 두 트랜잭션이 "정말로 겹쳤는지"를 PostgreSQL에 직접 물어본다.
 * 시간(sleep)으로 순서를 맞추면 느린 환경에서 우연히 통과하거나 실패하므로, 잠금 대기가 생긴 것을 확인한 뒤 진행한다.
 */
public final class LockWaits {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private LockWaits() {
    }

    /** 다른 트랜잭션의 행 잠금을 기다리는 세션이 하나 이상 생길 때까지 기다린다. */
    public static void awaitBlockedOnLock(JdbcTemplate jdbcTemplate) {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (countLockWaiters(jdbcTemplate) == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("잠금을 기다리는 트랜잭션이 생기지 않음");
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    private static int countLockWaiters(JdbcTemplate jdbcTemplate) {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
                Integer.class);
        return count == null ? 0 : count;
    }

    /** 테스트 스레드끼리 신호를 주고받을 때 쓴다. 제한 시간 안에 신호가 없으면 실패. */
    public static void await(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                throw new AssertionError("대기 시간 초과");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
