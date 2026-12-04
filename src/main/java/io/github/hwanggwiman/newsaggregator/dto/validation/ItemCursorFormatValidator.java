package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class ItemCursorFormatValidator implements ConstraintValidator<ItemCursorFormat, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        try {
            ItemCursor.decode(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
