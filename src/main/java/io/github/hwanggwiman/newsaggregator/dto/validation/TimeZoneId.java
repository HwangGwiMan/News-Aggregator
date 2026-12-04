package io.github.hwanggwiman.newsaggregator.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * java.time.ZoneId로 해석할 수 있는 시간대 이름인지 검사한다(예: Asia/Seoul). null이나 빈 값은 통과시킨다.
 */
@Documented
@Constraint(validatedBy = TimeZoneIdValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface TimeZoneId {

    String message() default "알 수 없는 시간대입니다 (예: Asia/Seoul, UTC)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
