package io.github.hwanggwiman.newsaggregator.controller;

import io.github.hwanggwiman.newsaggregator.dto.CurrentUserResponse;
import io.github.hwanggwiman.newsaggregator.dto.LoginRequest;
import io.github.hwanggwiman.newsaggregator.service.auth.LoginAttemptLimiter;
import io.github.hwanggwiman.newsaggregator.service.auth.LoginRateLimitedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 로그인·로그아웃·로그인 상태 확인. 계약은 CLAUDE.md "API 인증".
 *
 * <p>Spring Security의 폼 로그인을 쓰지 않는 이유: 폼 로그인은 성공·실패 때 페이지로 보내도록 만들어져 있어 JSON 본문과
 * ProblemDetail 오류를 쓰려면 처리기를 여럿 바꿔 끼워야 한다. 여기서는 그 일을 순서대로 직접 한다.
 *
 * <p>로그: 로그인 성공·실패를 INFO로 접속 주소와 함께 남긴다. 공개 서버라 비밀번호를 넣어 보는 시도나 내가 아닌 로그인을
 * 알아볼 수 있게. <b>입력한 아이디·비밀번호는 남기지 않는다</b>: 아이디 칸에 비밀번호를 잘못 넣는 일이 있다. 막힌 요청(429)은
 * 남기지 않는다(막기 시작할 때 {@code LoginAttemptLimiter}가 한 번 남김). 실패 로그도 곳마다 창에 최대 시도 횟수만큼이다.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public AuthController(AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository, CsrfTokenRepository csrfTokenRepository,
            LoginAttemptLimiter loginAttemptLimiter) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.csrfTokenRepository = csrfTokenRepository;
        this.loginAttemptLimiter = loginAttemptLimiter;
    }

    /** 로그인한 사용자. 로그인하지 않았으면 Security가 먼저 401로 답한다. */
    @GetMapping("/me")
    public CurrentUserResponse me(Authentication authentication) {
        return new CurrentUserResponse(authentication.getName());
    }

    /**
     * 틀리면 {@code BadCredentialsException} → 401, 시도가 너무 많으면 429 (ApiExceptionHandler).
     *
     * <p>주소({@code getRemoteAddr})는 운영에서 Caddy가 보낸 {@code X-Forwarded-For}의 값이다
     * ({@code server.forward-headers-strategy: native}).
     */
    @PostMapping("/login")
    public ResponseEntity<Void> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        String clientAddress = request.getRemoteAddr();
        loginAttemptLimiter.tryAcquire(clientAddress).ifPresent(retryAfter -> {
            throw new LoginRateLimitedException(retryAfter);
        });
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(body.username(), body.password()));
        } catch (AuthenticationException e) {
            log.info("로그인 실패 (주소 {})", clientAddress);
            throw e;
        }
        loginAttemptLimiter.reset(clientAddress);

        // 세션 고정 공격 방지: 로그인 전에 쓰던 세션이 있으면 ID를 바꾼다. 남이 심어 둔 세션 ID로 로그인되지 않게
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        contextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        // 로그인 전의 CSRF 토큰은 로그인하지 않은 상태에서 노출됐을 수 있으므로 새로 만들어 이 응답에서 내려보낸다
        renewCsrfToken(request, response);
        log.info("로그인 성공 (주소 {})", clientAddress);
        return ResponseEntity.noContent().build();
    }

    /** 로그인하지 않았어도 204 (몇 번 불러도 결과가 같다). */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        contextHolder.clearContext();
        renewCsrfToken(request, response);
        return ResponseEntity.noContent().build();
    }

    /**
     * 토큰을 지우기만 하면 다음 응답에서야 새 쿠키가 생겨, 화면이 바로 보내는 POST가 토큰 없이 나가 403이 된다.
     * 그래서 새 토큰을 이 응답에 바로 싣는다.
     */
    private void renewCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
    }
}
