package io.github.hwanggwiman.newsaggregator.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class HtmlSelectorsTest {

    @Test
    void blankOptionalValuesBecomeNullAndValuesAreStripped() {
        HtmlSelectors selectors = new HtmlSelectors(" ul.news > li ", "", "  ", null, " time ", " ");

        assertThat(selectors).isEqualTo(new HtmlSelectors("ul.news > li", null, null, null, "time", null));
        assertThat(selectors.zone()).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void itemSelectorIsRequired(String itemSelector) {
        assertThatThrownBy(() -> new HtmlSelectors(itemSelector, null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ul >", "a[href", "div:has(", "::"})
    void rejectsSelectorsJsoupCannotParse(String selector) {
        assertThat(HtmlSelectors.isValidSelector(selector)).isFalse();
        assertThatThrownBy(() -> new HtmlSelectors(selector, null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HtmlSelectors("li", selector, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsTooLongSelector() {
        String tooLong = "a".repeat(HtmlSelectors.MAX_SELECTOR_LENGTH + 1); // 문법은 맞는 태그 이름

        assertThatThrownBy(() -> new HtmlSelectors(tooLong, null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void timeZoneMustBeKnown() {
        assertThat(new HtmlSelectors("li", null, null, null, null, "Asia/Seoul").zone())
                .isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(new HtmlSelectors("li", null, null, null, null, "+09:00").zone()).isEqualTo(ZoneId.of("+09:00"));

        assertThatThrownBy(() -> new HtmlSelectors("li", null, null, null, null, "Mars/Base"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
