package io.github.hwanggwiman.newsaggregator.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * http/https 절대 URL인지 검사한다. null은 통과시킨다(Bean Validation 관례: 필수 여부는 @NotNull이 따로 맡음).
 * 규칙은 엔티티와 같은 Source.isHttpUrl을 쓴다.
 */
@Documented
@Constraint(validatedBy = HttpUrlValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface HttpUrl {

    String message() default "http 또는 https로 시작하는 절대 URL이어야 합니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
