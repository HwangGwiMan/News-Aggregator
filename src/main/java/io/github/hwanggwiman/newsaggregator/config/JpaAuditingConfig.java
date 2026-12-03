package io.github.hwanggwiman.newsaggregator.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * createdAt/updatedAt 자동 기록을 켠다.
 * 메인 애플리케이션 클래스가 아니라 별도 설정 클래스에 두면,
 * @DataJpaTest 같은 슬라이스 테스트에서 필요할 때만 @Import로 골라 쓸 수 있다.
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing
public class JpaAuditingConfig {
}
