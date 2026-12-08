package io.github.hwanggwiman.newsaggregator.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 한 줄로 쓰는 값(소스 이름 등)에 제어 문자(줄 바꿈·탭 포함)가 없는지 검사한다. null은 통과.
 *
 * <p>앞뒤 공백은 저장할 때 지우므로 보지 않는다: 붙여 넣으며 딸려 온 끝의 줄 바꿈은 받아 주고,
 * 안쪽에 남은 제어 문자만 거부한다(조용히 고치지 않고 알려 줌). 판단은 domain.ControlCharacters.
 */
@Documented
@Constraint(validatedBy = NoControlCharactersValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface NoControlCharacters {

    String message() default "제어 문자(줄 바꿈·탭 등 보이지 않는 글자)를 쓸 수 없습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
