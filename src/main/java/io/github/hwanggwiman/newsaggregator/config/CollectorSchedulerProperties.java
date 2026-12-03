package io.github.hwanggwiman.newsaggregator.config;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml의 collector.scheduler.* 설정.
 *
 * @param enabled    자동 수집 켜기/끄기 (테스트에서는 build.gradle.kts에서 끈다)
 * @param fixedDelay 이전 실행이 끝난 뒤 다음 실행까지의 간격
 * @param batchSize  한 번 실행에서 수집할 최대 소스 수
 */
@ConfigurationProperties("collector.scheduler")
public record CollectorSchedulerProperties(boolean enabled, Duration fixedDelay, int batchSize) {

    public CollectorSchedulerProperties {
        Objects.requireNonNull(fixedDelay, "collector.scheduler.fixed-delay");
        if (batchSize < 1) {
            throw new IllegalArgumentException("collector.scheduler.batch-size는 1 이상이어야 함: " + batchSize);
        }
    }
}
