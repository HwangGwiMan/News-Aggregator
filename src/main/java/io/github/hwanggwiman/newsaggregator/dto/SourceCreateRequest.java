package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.validation.HttpUrl;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 소스 등록 요청. 숫자 제한은 Source의 상수를 그대로 써서 엔티티/DB 규칙과 어긋나지 않게 한다.
 *
 * @param fetchIntervalMinutes 생략하면 기본값(30분)
 */
public record SourceCreateRequest(
        @NotBlank @Size(max = Source.MAX_NAME_LENGTH) String name,
        @NotNull SourceType type,
        @NotNull @HttpUrl String url,
        @Min(Source.MIN_FETCH_INTERVAL_MINUTES) @Max(Source.MAX_FETCH_INTERVAL_MINUTES) Integer fetchIntervalMinutes) {
}
