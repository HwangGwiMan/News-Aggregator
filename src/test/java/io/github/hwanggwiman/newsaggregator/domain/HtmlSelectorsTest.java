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

    @ParameterizedTest
    @ValueSource(strings = {"a[title=x\u0000]", "li\u0000", "a[title=\"\u0007\"]", "ul\u000B>li"})
    void rejectsControlCharacters(String selector) {
        // 속성 값 안의 NUL은 jsoup이 문법 오류로 보지 않지만 jsonb가 받지 않는다
        assertThat(HtmlSelectors.isValidSelector(selector)).isFalse();
        assertThatThrownBy(() -> new HtmlSelectors("li", null, selector, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void controlCharactersAtTheEndsAreStrippedLikeOtherWhitespace() {
        // 앞뒤는 저장할 때 지우므로(strip은 세로 탭 등도 공백으로 봄) 남지 않는다
        assertThat(new HtmlSelectors("li\u000B", null, null, null, null, null).itemSelector()).isEqualTo("li");
    }

    @Test
    void allowsSelectorsWrittenOnSeveralLines() {
        // CSS 공백(줄 바꿈·탭·CR·FF)은 선택자 문법의 일부라 막지 않는다
        String multiline = "ul.news >\n\tli,\r\n\fdiv.item";

        assertThat(HtmlSelectors.isValidSelector(multiline)).isTrue();
        assertThat(new HtmlSelectors(multiline, null, null, null, null, null).itemSelector()).isEqualTo(multiline);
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
