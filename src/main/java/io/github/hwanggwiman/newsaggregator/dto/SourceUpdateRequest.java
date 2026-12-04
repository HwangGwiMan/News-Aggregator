package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.dto.validation.HttpUrl;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 소스 부분 수정 요청(PATCH). null인 필드는 바꾸지 않는다.
 * 그래서 "있으면 검사" 형태의 제약만 쓴다. (@NotBlank는 null도 거부하므로 대신 공백이 아닌 글자를 요구하는 @Pattern)
 */
public record SourceUpdateRequest(
        @Size(max = Source.MAX_NAME_LENGTH) @Pattern(regexp = "(?s).*\\S.*", message = "공백만으로 된 이름은 쓸 수 없습니다")
        String name,
        @HttpUrl String url,
        @Min(Source.MIN_FETCH_INTERVAL_MINUTES) @Max(Source.MAX_FETCH_INTERVAL_MINUTES) Integer fetchIntervalMinutes,
        Boolean enabled) {
}
