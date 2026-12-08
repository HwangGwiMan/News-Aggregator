package io.github.hwanggwiman.newsaggregator.service.auth;

import java.time.Duration;

/** 로그인 시도가 너무 많아 받지 않음 ({@link LoginAttemptLimiter}). */
public class LoginRateLimitedException extends RuntimeException {

    private final Duration retryAfter;

    public LoginRateLimitedException(Duration retryAfter) {
        super("로그인 시도가 너무 많습니다. 잠시 뒤에 다시 시도하세요");
        this.retryAfter = retryAfter;
    }

    /** 다시 시도할 수 있을 때까지 남은 시간. */
    public Duration getRetryAfter() {
        return retryAfter;
    }
}
