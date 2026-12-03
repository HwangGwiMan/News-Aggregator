package io.github.hwanggwiman.newsaggregator.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 현재 시각을 Clock 빈으로 주입한다.
 * 코드에서 Instant.now()를 직접 부르면 테스트에서 시각을 고정할 수 없으므로,
 * 현재 시각이 필요한 곳은 이 Clock을 주입받아 쓰고 테스트에서는 Clock.fixed(...)를 넣는다.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
