package io.github.hwanggwiman.newsaggregator.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 검색어 해석과 LIKE 이스케이프는 DB 없이 확인한다. */
class SearchTermsTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\n", "\u00a0", "\u3000"})
    void blankMeansNoSearch(String query) {
        assertThat(SearchTerms.parse(query)).isNull();
    }

    @Test
    void nullMeansNoSearch() {
        assertThat(SearchTerms.parse(null)).isNull();
    }

    @Test
    void splitsOnAnyUnicodeWhitespace() {
        // 일반 공백, 줄 바꿈 없는 공백(U+00A0), 전각 공백(U+3000), 탭, 줄 바꿈
        SearchTerms terms = SearchTerms.parse("  경제 성장\u00a0발표\u3000전망\t물가\n");

        assertThat(terms.words()).containsExactly("경제", "성장", "발표", "전망", "물가");
    }

    @Test
    void removesDuplicateWords() {
        assertThat(SearchTerms.parse("경제 경제 성장").words()).containsExactly("경제", "성장");
    }

    @Test
    void allowsUpToMaxWords() {
        assertThat(SearchTerms.parse("가 나 다 라 마").words()).hasSize(SearchTerms.MAX_WORDS);
        assertThatThrownBy(() -> SearchTerms.parse("가 나 다 라 마 바")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lengthIsCountedAfterCollapsingWhitespace() {
        String word = "가".repeat(SearchTerms.MAX_LENGTH);
        assertThat(SearchTerms.parse(word).words()).containsExactly(word);
        assertThatThrownBy(() -> SearchTerms.parse(word + "나")).isInstanceOf(IllegalArgumentException.class);

        // 50 + 공백 하나 + 49 = 100자. 입력에 공백이 많아도 하나로 센다.
        String spaced = "가".repeat(50) + "          " + "나".repeat(49);
        assertThat(SearchTerms.parse(spaced).words()).hasSize(2);
    }

    @Test
    void lengthIsCountedInCharactersNotUtf16Units() {
        // 이모지는 char 2개지만 한 글자로 센다.
        assertThat(SearchTerms.parse("😀".repeat(SearchTerms.MAX_LENGTH))).isNotNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "경제      | %경제%",
            "100%      | %100\\%%",
            "snake_case| %snake\\_case%",
            "C:\\temp  | %C:\\\\temp%",
            "\\%       | %\\\\\\%%",
    })
    void escapesLikeWildcards(String word, String pattern) {
        assertThat(new SearchTerms(List.of(word)).likePatterns()).containsExactly(pattern);
    }

    @Test
    void detectsControlCharactersButNotWhitespaceSeparators() {
        // 탭·줄 바꿈은 공백이라 단어를 나눌 뿐이다
        assertThat(SearchTerms.containsControlCharacter("경제\t성장\n금리")).isFalse();
        assertThat(SearchTerms.parse("경제\t성장\n금리").words()).containsExactly("경제", "성장", "금리");
        assertThat(SearchTerms.containsControlCharacter("경제\u0000")).isTrue();
        assertThat(SearchTerms.containsControlCharacter("경제 \u0007")).isTrue();
        assertThat(SearchTerms.containsControlCharacter(null)).isFalse();
    }

    @Test
    void rejectsWordWithControlCharacter() {
        assertThatThrownBy(() -> SearchTerms.parse("a\u0000b")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SearchTerms(List.of("벨\u0007"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidWords() {
        assertThatThrownBy(() -> new SearchTerms(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SearchTerms(List.of(""))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SearchTerms(List.of("경제 성장"))).isInstanceOf(IllegalArgumentException.class);
    }
}
