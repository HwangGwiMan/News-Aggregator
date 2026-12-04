package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.dto.validation.CssSelector;
import io.github.hwanggwiman.newsaggregator.dto.validation.TimeZoneId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * HTML 소스의 선택자 설정 (등록/수정 요청과 응답에 함께 쓴다). 필드의 뜻은 domain.HtmlSelectors를 보라.
 *
 * <p>모양이 같은 domain.HtmlSelectors를 그대로 쓰지 않는 이유: 그것은 DB(jsonb)에 저장되는 형식이다.
 * API 필드 이름을 바꾸거나 저장 형식을 바꿀 때 서로 끌려가지 않게, API 규칙대로 dto는 따로 둔다.
 * 비어 있는 선택자는 "기본값 사용"이라 허용한다(도메인에서 null로 바뀐다).
 */
public record HtmlSelectorsDto(
        @NotBlank @Size(max = HtmlSelectors.MAX_SELECTOR_LENGTH) @CssSelector String itemSelector,
        @Size(max = HtmlSelectors.MAX_SELECTOR_LENGTH) @CssSelector String linkSelector,
        @Size(max = HtmlSelectors.MAX_SELECTOR_LENGTH) @CssSelector String titleSelector,
        @Size(max = HtmlSelectors.MAX_SELECTOR_LENGTH) @CssSelector String summarySelector,
        @Size(max = HtmlSelectors.MAX_SELECTOR_LENGTH) @CssSelector String publishedAtSelector,
        @TimeZoneId String timeZone) {

    /** 검증(@Valid)을 통과한 뒤에 부른다. */
    public HtmlSelectors toDomain() {
        return new HtmlSelectors(itemSelector, linkSelector, titleSelector, summarySelector, publishedAtSelector, timeZone);
    }

    /** HTML 소스가 아니면(null) null. */
    public static HtmlSelectorsDto from(HtmlSelectors selectors) {
        if (selectors == null) {
            return null;
        }
        return new HtmlSelectorsDto(selectors.itemSelector(), selectors.linkSelector(), selectors.titleSelector(),
                selectors.summarySelector(), selectors.publishedAtSelector(), selectors.timeZone());
    }
}
