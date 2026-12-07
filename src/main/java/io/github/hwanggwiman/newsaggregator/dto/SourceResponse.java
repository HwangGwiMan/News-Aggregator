package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import java.time.Instant;
import java.util.List;

/**
 * 소스 응답. 설정 값과 수집 상태를 함께 보여준다.
 * 조건부 요청 값(etag, lastModified)은 수집기 내부용이라 내보내지 않는다. html은 HTML 소스만 있고 다른 유형은 null.
 * labels는 이름순(없으면 빈 목록).
 * 시각은 UTC ISO-8601 문자열로 나간다(예: 2026-12-04T01:23:45Z). 시간대 변환은 화면에서 한다.
 */
public record SourceResponse(
        Long id,
        String name,
        SourceType type,
        String url,
        HtmlSelectorsDto html,
        List<String> labels,
        boolean enabled,
        int fetchIntervalMinutes,
        Instant nextFetchAt,
        Instant lastFetchedAt,
        int consecutiveFailures,
        String lastError,
        Instant createdAt,
        Instant updatedAt) {

    public static SourceResponse from(Source source) {
        return new SourceResponse(
                source.getId(),
                source.getName(),
                source.getType(),
                source.getUrl(),
                HtmlSelectorsDto.from(source.getHtmlSelectors()),
                source.getLabels(),
                source.isEnabled(),
                source.getFetchIntervalMinutes(),
                source.getNextFetchAt(),
                source.getLastFetchedAt(),
                source.getConsecutiveFailures(),
                source.getLastError(),
                source.getCreatedAt(),
                source.getUpdatedAt());
    }
}
