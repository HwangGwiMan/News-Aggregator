package io.github.hwanggwiman.newsaggregator.service.auth;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LoginAttemptLimiterTest {

    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-08T00:00:00Z"));
    private final LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock, 5, WINDOW, 100);

    private void use(String address, int times) {
        for (int i = 0; i < times; i++) {
            assertThat(limiter.tryAcquire(address)).as("시도 %d", i + 1).isEmpty();
        }
    }

    @Test
    void sixthAttemptInWindowIsBlockedWithRemainingTime() {
        use("203.0.113.1", 5);
        clock.advance(Duration.ofMinutes(4));

        assertThat(limiter.tryAcquire("203.0.113.1")).contains(Duration.ofMinutes(11));
    }

    @Test
    void blockedAttemptsDoNotExtendTheWindow() {
        use("203.0.113.1", 5);
        for (int i = 0; i < 10; i++) {
            clock.advance(Duration.ofMinutes(1));
            assertThat(limiter.tryAcquire("203.0.113.1")).isPresent();
        }

        clock.advance(Duration.ofMinutes(5));

        assertThat(limiter.tryAcquire("203.0.113.1")).isEmpty();
    }

    @Test
    void newWindowStartsWhenTheOldOneIsOver() {
        use("203.0.113.1", 5);
        clock.advance(WINDOW);

        use("203.0.113.1", 5);
        assertThat(limiter.tryAcquire("203.0.113.1")).isPresent();
    }

    @Test
    void resetClearsTheCount() {
        use("203.0.113.1", 4);
        limiter.reset("203.0.113.1");

        use("203.0.113.1", 5);
        assertThat(limiter.tryAcquire("203.0.113.1")).isPresent();
    }

    @Test
    void addressesAreCountedSeparately() {
        use("203.0.113.1", 5);

        assertThat(limiter.tryAcquire("203.0.113.2")).isEmpty();
    }

    /** 확인과 기록이 한 번에 일어나야 한다: 동시에 20번 보내도 5번만 통과. */
    @Test
    void concurrentAttemptsCannotGetPastTheLimit() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger allowed = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                if (limiter.tryAcquire("203.0.113.1").isEmpty()) {
                    allowed.incrementAndGet();
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> future : futures) {
            future.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(allowed).hasValue(5);
    }

    /** IPv6는 /64가 한 곳: 같은 /64 안에서 주소를 바꿔도 같이 센다. */
    @Test
    void ipv6AddressesInTheSameSlash64ShareTheCount() {
        for (int i = 1; i <= 5; i++) {
            assertThat(limiter.tryAcquire("2001:db8:1:2::" + Integer.toHexString(i))).isEmpty();
        }

        assertThat(limiter.tryAcquire("2001:db8:1:2:ffff:ffff:ffff:ffff")).isPresent();
        assertThat(limiter.tryAcquire("2001:db8:1:3::1")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "203.0.113.1, 203.0.113.1",
        "2001:db8:1:2::1, 2001:db8:1:2::/64",
        "2001:0db8:0001:0002:aaaa:bbbb:cccc:dddd, 2001:db8:1:2::/64",
        "0:0:0:0:0:0:0:1, 0:0:0:0::/64",
    })
    void keyOf(String address, String key) {
        assertThat(LoginAttemptLimiter.keyOf(address)).isEqualTo(key);
    }

    /** 가득 차면 끝난 기록을 치우고, 그래도 가득이면 새 곳은 세지 않고 통과시킨다(주인을 막지 않게). */
    @Test
    void whenFullExpiredEntriesAreRemovedThenNewAddressesAreNotTracked() {
        LoginAttemptLimiter small = new LoginAttemptLimiter(clock, 1, WINDOW, 2);
        small.tryAcquire("203.0.113.1");
        small.tryAcquire("203.0.113.2");

        for (int i = 0; i < 3; i++) {
            assertThat(small.tryAcquire("203.0.113.3")).as("세지 않으므로 계속 통과").isEmpty();
        }
        assertThat(small.tryAcquire("203.0.113.1")).as("이미 세던 곳은 그대로 막힘").isPresent();

        clock.advance(WINDOW);
        small.tryAcquire("203.0.113.3");
        assertThat(small.tryAcquire("203.0.113.3")).as("끝난 기록을 치운 자리에서 다시 셈").isPresent();
    }
}
