package io.github.hwanggwiman.newsaggregator.dto;

/** 로그인한 사용자 ({@code GET /api/auth/me}). */
public record CurrentUserResponse(String username) {
}
