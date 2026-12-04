package io.github.hwanggwiman.newsaggregator.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * jsoup이 해석할 수 있는 CSS 선택자인지 검사한다. null이나 빈 값은 "기본값 사용"이라 통과시킨다.
 * 판단은 domain.HtmlSelectors.isValidSelector 하나로 한다(엔티티 검사, 실제 수집과 같은 파서).
 */
@Documented
@Constraint(validatedBy = CssSelectorValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface CssSelector {

    String message() default "올바른 CSS 선택자가 아닙니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
