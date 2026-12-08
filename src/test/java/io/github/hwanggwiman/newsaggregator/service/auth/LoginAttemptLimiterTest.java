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
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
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

    // --- 로그 ---

    private static int count(CapturedOutput output, String text) {
        return output.getAll().split(java.util.regex.Pattern.quote(text), -1).length - 1;
    }

    /** 막기 시작할 때 곳마다 창에 한 번만 남긴다 (막힌 요청마다 남기면 공격 중 로그가 넘침). */
    @Test
    void blockIsLoggedOncePerWindow(CapturedOutput output) {
        use("203.0.113.1", 5);
        assertThat(output.getAll()).doesNotContain("막음");

        for (int i = 0; i < 10; i++) {
            limiter.tryAcquire("203.0.113.1");
        }
        assertThat(count(output, "로그인 시도가 15분에 5번을 넘어 막음 (주소 203.0.113.1, 2026-12-08T00:15:00Z까지)"))
                .isEqualTo(1);

        clock.advance(WINDOW);
        use("203.0.113.1", 5);
        limiter.tryAcquire("203.0.113.1");
        assertThat(count(output, "막음 (주소 203.0.113.1, 2026-12-08T00:30:00Z까지)")).as("다음 창에서 다시").isEqualTo(1);
    }

    /** IPv6는 센 단위(/64)를 남긴다. */
    @Test
    void blockLogShowsTheCountedPrefix(CapturedOutput output) {
        use("2001:db8:1:2::1", 5);
        limiter.tryAcquire("2001:db8:1:2::1");

        assertThat(output.getAll()).contains("막음 (주소 2001:db8:1:2::/64,");
    }

    @Test
    void fullWarningIsLoggedOncePerWindow(CapturedOutput output) {
        LoginAttemptLimiter small = new LoginAttemptLimiter(clock, 1, WINDOW, 1);
        small.tryAcquire("203.0.113.1");
        for (int i = 2; i < 10; i++) {
            small.tryAcquire("203.0.113." + i);
        }
        assertThat(count(output, "로그인 시도 기록이 가득 차서(1개)")).isEqualTo(1);

        clock.advance(Duration.ofMinutes(14));
        small.tryAcquire("203.0.113.20");
        assertThat(count(output, "가득 차서")).isEqualTo(1);

        // 15분이 지나면 끝난 기록을 치워 자리가 생기므로, 새 곳으로 다시 채운 뒤 확인
        clock.advance(Duration.ofMinutes(1));
        small.tryAcquire("203.0.113.30");
        small.tryAcquire("203.0.113.31");
        assertThat(count(output, "가득 차서")).as("창 길이가 지나면 다시").isEqualTo(2);
    }
}
