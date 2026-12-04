package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class HttpUrlValidator implements ConstraintValidator<HttpUrl, String> {

    /** 앞뒤 공백은 서비스가 지우므로, 지운 값으로 검사한다. */
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || Source.isHttpUrl(value.strip());
    }
}
