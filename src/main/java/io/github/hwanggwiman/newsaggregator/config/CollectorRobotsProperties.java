package io.github.hwanggwiman.newsaggregator.config;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * robots.txt 확인 설정 (collector.robots.*). 확인 대상은 SourceType.respectsRobotsTxt()가 정한다.
 *
 * @param enabled   false면 확인하지 않는다(모두 허용). 운영에서는 켜 둔다
 * @param agentName robots.txt의 User-agent 줄과 비교할 우리 이름(제품 토큰). User-Agent 헤더의 앞부분과 같게 둔다
 * @param cacheTtl  받은 robots.txt를 다시 쓰는 시간. RFC 9309는 24시간보다 오래된 사본을 쓰지 말라고 권한다
 * @param maxSize   이만큼만 읽어 해석한다. RFC 9309는 적어도 500KiB는 해석하라고 정한다
 */
@ConfigurationProperties("collector.robots")
public record CollectorRobotsProperties(boolean enabled, String agentName, Duration cacheTtl, DataSize maxSize) {

    public CollectorRobotsProperties {
        Objects.requireNonNull(agentName, "collector.robots.agent-name");
        Objects.requireNonNull(cacheTtl, "collector.robots.cache-ttl");
        Objects.requireNonNull(maxSize, "collector.robots.max-size");
        if (agentName.isBlank()) {
            throw new IllegalArgumentException("collector.robots.agent-name이 비어 있음");
        }
    }
}
