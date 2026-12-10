package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.dto.validation.HttpUrl;
import jakarta.validation.constraints.NotNull;

/**
 * 피드 찾기 요청. 사이트 주소(첫 페이지 등)나 피드 주소를 받는다.
 * 검증은 등록·미리보기와 같고, 서버가 앞뒤 공백을 지우고 한글 도메인을 punycode로 바꿔 요청한다.
 */
public record FeedDiscoveryRequest(@NotNull @HttpUrl String url) {
}
