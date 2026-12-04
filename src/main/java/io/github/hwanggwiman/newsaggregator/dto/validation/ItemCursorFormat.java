package io.github.hwanggwiman.newsaggregator.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 이 서버가 만든 기사 목록 커서(dto.ItemCursor)인지 검사한다. null이나 빈 문자열은 "첫 페이지"라 통과시킨다.
 * 해석 규칙은 ItemCursor.decode 하나만 쓴다.
 */
@Documented
@Constraint(validatedBy = ItemCursorFormatValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ItemCursorFormat {

    String message() default "올바른 커서가 아닙니다. 이전 응답의 nextCursor를 그대로 보내세요";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
