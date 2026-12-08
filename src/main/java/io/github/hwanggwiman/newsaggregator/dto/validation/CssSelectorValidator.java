package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.domain.ControlCharacters;
import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class CssSelectorValidator implements ConstraintValidator<CssSelector, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String selector = value.strip(); // 엔티티(HtmlSelectors)와 같이 앞뒤 공백을 지운 값으로 판단
        if (ControlCharacters.containsExceptCssWhitespace(selector)) {
            // 보이지 않는 글자라 "올바른 CSS 선택자가 아닙니다"로는 원인을 찾을 수 없다
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(
                    "선택자에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다 (줄 바꿈·탭은 쓸 수 있음)").addConstraintViolation();
            return false;
        }
        return HtmlSelectors.isValidSelector(selector);
    }
}
