package io.github.hwanggwiman.newsaggregator.config;

import io.github.hwanggwiman.newsaggregator.service.auth.LoginAttemptLimiter;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * API 인증: 한 명이 쓰는 세션 로그인. 결정과 이유는 CLAUDE.md "API 인증".
 *
 * <ul>
 *   <li>{@code /api/**}는 로그인 필요. 로그인·로그아웃만 열려 있다
 *   <li>화면 파일·화면 주소·{@code /actuator/health}(GET)는 로그인 없이. 로그인 화면도 화면 안에 있기 때문
 *   <li>로그인은 Spring Security의 폼 로그인 대신 JSON API({@code AuthController})로 한다. 실패해도 리다이렉트하지
 *       않고 ProblemDetail을 줘야 하기 때문
 *   <li>CSRF: 쿠키 토큰({@code XSRF-TOKEN} 쿠키 → {@code X-XSRF-TOKEN} 헤더). 세션 쿠키는 다른 사이트에서 보낸 요청에도
 *       붙으므로, 그 사이트가 읽을 수 없는 쿠키 값을 헤더로 함께 보내게 해서 막는다
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, CookieCsrfTokenRepository csrfTokenRepository,
            SecurityContextRepository securityContextRepository,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) throws Exception {
        http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/logout").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        // 오류 응답을 만드는 내부 요청이 401로 바뀌지 않게
                        .requestMatchers("/error").permitAll()
                        // 화면 파일·화면 주소(SPA fallback)·health. 화면 쪽은 읽기만 있다
                        .requestMatchers(HttpMethod.GET, "/**").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/**").permitAll()
                        .anyRequest().authenticated())
                // spa(): 헤더로 온 토큰은 그대로 비교하고, 쿠키가 없으면 어느 응답에서든(401인 첫 GET /api/auth/me 포함) 만들어
                // 내려보낸다. 7.2의 spa()는 요청마다 토큰을 불러오므로 옛 문서의 "토큰을 불러오는 필터"는 필요 없다
                // (AuthIntegrationTest가 첫 응답의 쿠키를 확인)
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                // 로그인하지 않은 요청을 "로그인 뒤 다시 보낼 요청"으로 세션에 저장하지 않는다. 저장하면 아무 요청마다 세션이
                // 만들어져(7일 유지) 메모리가 늘어난다. 로그인 뒤 돌아갈 곳은 화면이 기억한다
                .requestCache(cache -> cache.disable())
                // API라서 로그인 페이지로 보내지 않고 ProblemDetail로 답한다 (ApiExceptionHandler)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, e) ->
                                exceptionResolver.resolveException(request, response, null, e))
                        .accessDeniedHandler((request, response, e) ->
                                exceptionResolver.resolveException(request, response, null, e)))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                // 로그아웃도 AuthController (204, CSRF 토큰 교체)
                .logout(logout -> logout.disable());
        return http.build();
    }

    /** 화면 스크립트가 값을 읽어 헤더로 보내야 하므로 HttpOnly가 아니다. Secure는 요청이 https일 때 붙는다(Caddy 뒤). */
    @Bean
    CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return repository;
    }

    /** 로그인한 정보는 세션에 둔다. AuthController가 로그인할 때 같은 저장소에 저장한다. */
    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    UserDetailsService userDetailsService(AuthProperties properties) {
        properties.requireBcryptHash();
        return new InMemoryUserDetailsManager(User.withUsername(properties.username())
                .password(properties.passwordHash())
                .roles("OWNER")
                .build());
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService userDetailsService, AuthProperties properties) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoderFor(properties.passwordHash()));
        return new ProviderManager(provider);
    }

    /**
     * 설정한 해시와 같은 비용(반복 횟수)의 bcrypt. 비교는 해시에 적힌 비용으로 하므로 비용은 없는 아이디일 때만 쓰인다:
     * DaoAuthenticationProvider는 없는 아이디에도 이 비용으로 만든 가짜 해시와 비교해서 응답 시간으로 아이디가 맞는지 알 수
     * 없게 한다. 기본 비용(10)이면 caddy가 만든 해시(14)보다 16배 빨라 시간 차이가 난다.
     */
    static BCryptPasswordEncoder passwordEncoderFor(String passwordHash) {
        // 형식은 AuthProperties가 확인했다: $2a$14$...
        return new BCryptPasswordEncoder(Integer.parseInt(passwordHash.substring(4, 6)));
    }

    /** IP당 15분에 5번 실패하면 남은 시간 동안 로그인을 받지 않는다. 기록은 1만 곳까지(한 곳에 100바이트 남짓). */
    @Bean
    LoginAttemptLimiter loginAttemptLimiter(Clock clock) {
        return new LoginAttemptLimiter(clock, 5, Duration.ofMinutes(15), 10_000);
    }
}
