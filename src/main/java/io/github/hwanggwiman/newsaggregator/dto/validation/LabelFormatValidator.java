package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.domain.SourceLabels;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class LabelFormatValidator implements ConstraintValidator<LabelFormat, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        String normalized = SourceLabels.normalize(value);
        if (normalized == null || normalized.isEmpty()) {
            return true;
        }
        String problem = SourceLabels.problemOf(normalized);
        if (problem == null) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(MessageTemplates.literal(problem)).addConstraintViolation();
        return false;
    }
}
