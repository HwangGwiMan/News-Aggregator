package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class HtmlSelectorsMatchTypeValidator implements ConstraintValidator<HtmlSelectorsMatchType, SourceCreateRequest> {

    @Override
    public boolean isValid(SourceCreateRequest request, ConstraintValidatorContext context) {
        if (request == null || request.type() == null) {
            return true; // 유형이 없으면 type의 @NotNull이 알려 준다.
        }
        boolean isHtml = request.type() == SourceType.HTML;
        boolean hasSelectors = request.html() != null;
        if (isHtml == hasSelectors) {
            return true;
        }
        // 기본 위반(클래스 전체, 필드 이름 없음) 대신 html 필드에 붙인 위반을 만든다.
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(isHtml
                        ? "HTML 소스는 html(선택자 설정)이 필요합니다"
                        : "html(선택자 설정)은 HTML 소스에만 쓸 수 있습니다")
                .addPropertyNode("html")
                .addConstraintViolation();
        return false;
    }
}
