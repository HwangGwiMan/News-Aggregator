package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class SearchQueryFormatValidator implements ConstraintValidator<SearchQueryFormat, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (SearchTerms.containsControlCharacter(value)) {
            // 보이지 않는 글자라 "글자 수·단어 수 초과" 메시지로는 원인을 찾을 수 없다
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate("검색어에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다")
                    .addConstraintViolation();
            return false;
        }
        try {
            SearchTerms.parse(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
