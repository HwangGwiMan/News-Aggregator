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
 * 소스 라벨 목록이 규칙(정리한 뒤 1~30자, 제어 문자 없음, 소스당 10개)에 맞는지 검사한다. null(= 보내지 않음)은 통과.
 * 규칙은 domain.SourceLabels 하나만 쓴다 (@Size 등으로 따로 검사하면 공백 정리 전후로 세는 값이 어긋난다).
 * 틀린 이유마다 위반을 하나씩 만들어 `errors`에 `labels`로 모두 알려 준다.
 */
@Documented
@Constraint(validatedBy = SourceLabelsFormatValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface SourceLabelsFormat {

    String message() default "라벨은 " + SourceLabels.MAX_LENGTH + "자 이하로 소스당 "
            + SourceLabels.MAX_PER_SOURCE + "개까지 붙일 수 있습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
