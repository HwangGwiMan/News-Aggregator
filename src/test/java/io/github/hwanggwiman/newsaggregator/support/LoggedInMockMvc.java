package io.github.hwanggwiman.newsaggregator.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * MockMvc의 모든 요청을 로그인한 사용자가 CSRF 토큰과 함께 보낸 것으로 만든다.
 *
 * <p>로그인 자체가 관심이 아닌 API 테스트(소스·기사·라벨)용이다. 요청마다 {@code .with(user(..))}를 붙이지 않아도 되고,
 * 테스트가 확인하려는 것(검증, 상태 코드)이 인증 때문에 401·403으로 가려지지 않는다. 인증 규칙은
 * {@code AuthIntegrationTest}가 이것 없이 확인한다.
 *
 * <p>쓰는 법: {@code @Import(LoggedInMockMvc.class)}. {@code @WebMvcTest}라면 {@code SecurityConfig}, {@code ClockConfig}도
 * 함께 가져와야 실제 보안 설정으로 돈다 (슬라이스 테스트는 일반 {@code @Configuration}을 읽지 않는다).
 */
@TestConfiguration(proxyBeanMethods = false)
public class LoggedInMockMvc {

    @Bean
    MockMvcBuilderCustomizer loggedInRequests() {
        return builder -> builder.defaultRequest(get("/").with(user("tester")).with(csrf()));
    }
}
