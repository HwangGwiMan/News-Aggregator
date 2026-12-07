package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.domain.SourceLabels;
import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 라벨 하나(기사 목록 `?label=`)가 라벨 규칙에 맞는지 검사한다. null이나 공백뿐인 값은 "조건 없음"이라 통과.
 * 규칙에 맞지만 아무 소스에도 없는 라벨은 통과하고 빈 목록이 된다 (없는 sourceId와 같음).
 */
@Documented
@Constraint(validatedBy = LabelFormatValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface LabelFormat {

    String message() default "라벨은 " + SourceLabels.MAX_LENGTH + "자까지 쓸 수 있습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
