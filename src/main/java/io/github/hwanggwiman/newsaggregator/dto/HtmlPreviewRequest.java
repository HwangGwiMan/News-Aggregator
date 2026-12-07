package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.dto.validation.HttpUrl;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * HTML 선택자 미리보기 요청. 소스 등록 요청(SourceCreateRequest)의 url, html과 같은 검증을 쓴다.
 * 화면은 등록/수정 폼에 입력한 값을 그대로 보내 "이 설정으로 무엇이 수집되는지" 확인한다.
 */
public record HtmlPreviewRequest(
        @NotNull @HttpUrl String url,
        @NotNull @Valid HtmlSelectorsDto html) {
}
