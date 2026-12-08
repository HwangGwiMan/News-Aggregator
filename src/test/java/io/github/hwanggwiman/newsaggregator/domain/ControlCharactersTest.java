package io.github.hwanggwiman.newsaggregator.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ControlCharactersTest {

    @ParameterizedTest
    @ValueSource(strings = {"a\u0000b", "\u0007", "a\u001Fb", "a\u007Fb", "a\u009Fb", "a\tb", "a\nb", "a\rb", "a\fb"})
    void anyControlCharacter(String value) {
        assertThat(ControlCharacters.containsAny(value)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "경제 뉴스", "a b", " ", "　", "�", "😀", "a​b"})
    void ordinaryTextHasNone(String value) {
        // 줄 바꿈 없는 공백, 전각 공백, 대체 문자, 이모지, 폭 없는 공백(Cf)은 제어 문자(Cc)가 아니다
        assertThat(ControlCharacters.containsAny(value)).isFalse();
        assertThat(ControlCharacters.containsExceptCssWhitespace(value)).isFalse();
    }

    @Test
    void nullHasNone() {
        assertThat(ControlCharacters.containsAny(null)).isFalse();
        assertThat(ControlCharacters.containsExceptCssWhitespace(null)).isFalse();
    }

    @Test
    void cssWhitespaceIsAllowedOnlyByTheCssVariant() {
        // CSS 선택자는 여러 줄로 써도 되므로 탭·줄 바꿈·CR·FF는 허용하고 나머지 제어 문자는 막는다
        assertThat(ControlCharacters.containsExceptCssWhitespace("ul >\n\tli\r\f")).isFalse();
        assertThat(ControlCharacters.containsExceptCssWhitespace("a[title=x\u0000]")).isTrue();
        assertThat(ControlCharacters.containsExceptCssWhitespace("ul\u000B>li")).isTrue(); // 세로 탭은 CSS 공백이 아님
    }
}
