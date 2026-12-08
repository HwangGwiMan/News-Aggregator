package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.validation.HtmlSelectorsMatchType;
import io.github.hwanggwiman.newsaggregator.dto.validation.HttpUrl;
import io.github.hwanggwiman.newsaggregator.dto.validation.NoControlCharacters;
import io.github.hwanggwiman.newsaggregator.dto.validation.SourceLabelsFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 소스 등록 요청. 숫자 제한은 Source의 상수를 그대로 써서 엔티티/DB 규칙과 어긋나지 않게 한다.
 *
 * @param fetchIntervalMinutes 생략하면 기본값(30분)
 * @param html                 HTML 소스의 선택자 설정. HTML이면 필수, 다른 유형이면 보내지 않는다
 * @param labels               라벨. 생략하면 없음. 공백을 정리하고 같은 이름은 하나로 저장한다
 */
@HtmlSelectorsMatchType
public record SourceCreateRequest(
        @NotBlank @Size(max = Source.MAX_NAME_LENGTH) @NoControlCharacters String name,
        @NotNull SourceType type,
        @NotNull @HttpUrl String url,
        @Min(Source.MIN_FETCH_INTERVAL_MINUTES) @Max(Source.MAX_FETCH_INTERVAL_MINUTES) Integer fetchIntervalMinutes,
        @Valid HtmlSelectorsDto html,
        @SourceLabelsFormat List<String> labels) {
}
