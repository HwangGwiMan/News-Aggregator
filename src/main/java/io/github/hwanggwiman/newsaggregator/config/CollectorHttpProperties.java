package io.github.hwanggwiman.newsaggregator.config;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * application.yml의 collector.http.* 설정.
 * record로 만들면 생성자로 값이 주입되어, 앱 실행 중에 설정이 바뀔 수 없다.
 */
@ConfigurationProperties("collector.http")
public record CollectorHttpProperties(
        Duration connectTimeout,
        Duration readTimeout,
        DataSize maxBodySize,
        String userAgent) {

    public CollectorHttpProperties {
        Objects.requireNonNull(connectTimeout, "collector.http.connect-timeout");
        Objects.requireNonNull(readTimeout, "collector.http.read-timeout");
        Objects.requireNonNull(maxBodySize, "collector.http.max-body-size");
        Objects.requireNonNull(userAgent, "collector.http.user-agent");
    }
}
