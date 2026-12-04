package io.github.hwanggwiman.newsaggregator.dto.validation;

import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class SearchQueryFormatValidator implements ConstraintValidator<SearchQueryFormat, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        try {
            SearchTerms.parse(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
