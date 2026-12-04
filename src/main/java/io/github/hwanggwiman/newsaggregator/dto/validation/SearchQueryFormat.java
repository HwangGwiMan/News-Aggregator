package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 기사 검색어가 한도(길이, 단어 수) 안인지 검사한다. null이나 공백뿐인 값은 "검색 안 함"이라 통과시킨다.
 * 해석 규칙은 SearchTerms.parse 하나만 쓴다. (@Size로 따로 검사하면 공백을 세는 방식이 어긋날 수 있다)
 */
@Documented
@Constraint(validatedBy = SearchQueryFormatValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface SearchQueryFormat {

    String message() default "검색어는 " + SearchTerms.MAX_LENGTH + "자, 단어 "
            + SearchTerms.MAX_WORDS + "개까지 입력할 수 있습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
