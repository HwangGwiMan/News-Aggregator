package io.github.hwanggwiman.newsaggregator.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 소스 등록 요청에서 유형과 html(선택자 설정)이 짝이 맞는지 검사한다: HTML이면 필수, 다른 유형이면 없어야 한다.
 * 두 필드를 함께 봐야 하므로 클래스에 붙인다. 오류는 html 필드에 붙여, 다른 필드 오류와 같은 errors 형식으로 나간다.
 */
@Documented
@Constraint(validatedBy = HtmlSelectorsMatchTypeValidator.class)
@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface HtmlSelectorsMatchType {

    String message() default "HTML 소스에만, 그리고 HTML 소스에는 반드시 html 설정이 있어야 합니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
