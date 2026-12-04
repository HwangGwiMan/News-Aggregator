package io.github.hwanggwiman.newsaggregator.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 현재 시각을 Clock 빈으로 주입한다.
 * 코드에서 Instant.now()를 직접 부르면 테스트에서 시각을 고정할 수 없으므로,
 * 현재 시각이 필요한 곳은 이 Clock을 주입받아 쓰고 테스트에서는 Clock.fixed(...)를 넣는다.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    /**
     * 마이크로초 단위로 끊는 시스템 시계. PostgreSQL timestamptz는 마이크로초까지만 저장하므로,
     * 나노초 시각을 쓰면 저장 직후 응답(나노초)과 다시 읽은 값(마이크로초)이 달라진다.
     */
    public static Clock systemMicros() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }

    @Bean
    public Clock clock() {
        return systemMicros();
    }
}
