package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.domain.SourceLabels;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.List;

public class SourceLabelsFormatValidator implements ConstraintValidator<SourceLabelsFormat, List<String>> {

    @Override
    public boolean isValid(List<String> labels, ConstraintValidatorContext context) {
        if (labels == null) {
            return true;
        }
        List<String> problems = SourceLabels.problemsOf(SourceLabels.normalizeAll(labels));
        if (problems.isEmpty()) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        for (String problem : problems) {
            context.buildConstraintViolationWithTemplate(MessageTemplates.literal(problem)).addConstraintViolation();
        }
        return false;
    }
}
