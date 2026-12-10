package io.github.hwanggwiman.newsaggregator.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SourceNamesTest {

    @Test
    void controlCharactersAndUnicodeSpacesBecomeOneSpace() {
        assertThat(SourceNames.suggest("전체\u0000기사\t 모음　")).isEqualTo("전체 기사 모음");
        assertThat(SourceNames.suggest("줄\n바꿈 공백")).isEqualTo("줄 바꿈 공백");
    }

    @Test
    void blankOrNullBecomesNull() {
        assertThat(SourceNames.suggest("   ")).isNull();
        assertThat(SourceNames.suggest("\u0000\t")).isNull();
        assertThat(SourceNames.suggest(null)).isNull();
    }

    @Test
    void longNameIsCutWithoutSplittingSurrogatePair() {
        assertThat(SourceNames.suggest("가".repeat(Source.MAX_NAME_LENGTH + 5)))
                .isEqualTo("가".repeat(Source.MAX_NAME_LENGTH));
        // 99글자 + 이모지(두 칸)는 100칸을 넘으므로 이모지를 반으로 자르지 않고 뺀다
        assertThat(SourceNames.suggest("가".repeat(Source.MAX_NAME_LENGTH - 1) + "😀끝"))
                .isEqualTo("가".repeat(Source.MAX_NAME_LENGTH - 1));
    }

    @Test
    void resultPassesSourceNameRules() {
        String name = SourceNames.suggest(" 이름\u0007 ".repeat(40));

        assertThat(name.length()).isLessThanOrEqualTo(Source.MAX_NAME_LENGTH);
        assertThat(ControlCharacters.containsAny(name)).isFalse();
        assertThat(name).isEqualTo(name.strip());
    }
}
