package io.github.hwanggwiman.newsaggregator.config;

import java.time.Clock;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * createdAt/updatedAt 자동 기록을 켠다.
 * 메인 애플리케이션 클래스가 아니라 별도 설정 클래스에 두면,
 * @DataJpaTest 같은 슬라이스 테스트에서 필요할 때만 @Import로 골라 쓸 수 있다.
 *
 * <p>기록 시각은 Clock 빈에서 가져온다(없으면 ClockConfig와 같은 마이크로초 시계).
 * 기본값은 시스템 시각을 나노초 그대로 쓰기 때문에, DB에서 다시 읽은 값과 달라지고 테스트에서 고정할 수도 없다.
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
public class JpaAuditingConfig {

    /** ObjectProvider: Clock 빈이 없는 슬라이스 테스트에서도 이 설정만 @Import해서 쓸 수 있게 한다. */
    @Bean
    public DateTimeProvider auditingDateTimeProvider(ObjectProvider<Clock> clock) {
        return () -> Optional.of(clock.getIfAvailable(ClockConfig::systemMicros).instant());
    }
}
