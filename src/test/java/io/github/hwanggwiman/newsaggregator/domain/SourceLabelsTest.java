package io.github.hwanggwiman.newsaggregator.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 라벨 정리·검사 규칙. 요청 검증과 엔티티가 같은 함수를 쓰므로 규칙은 여기서 확인한다. */
class SourceLabelsTest {

    @Test
    void normalizeCollapsesUnicodeWhitespaceAndStrips() {
        // 줄 바꿈 없는 공백(U+00A0), 전각 공백(U+3000), 탭·줄 바꿈도 공백 하나로
        assertThat(SourceLabels.normalize("  국내 　경제\t\n뉴스  ")).isEqualTo("국내 경제 뉴스");
        assertThat(SourceLabels.normalize(null)).isNull();
    }

    @Test
    void normalizeAllMergesSameNamesKeepingFirstOrder() {
        assertThat(SourceLabels.normalizeAll(List.of("IT", " 경제 ", "경제", "IT")))
                .containsExactly("IT", "경제");
    }

    @Test
    void caseIsSignificant() {
        // 대소문자를 구분한다(이슈 #53 결정): 다른 라벨이다.
        assertThat(SourceLabels.normalizeAll(List.of("AI", "ai"))).containsExactly("AI", "ai");
    }

    @Test
    void lengthCountsCodePointsUpToThirty() {
        String thirty = "가".repeat(29) + "😀"; // 이모지는 UTF-16으로 2단위지만 한 글자
        assertThat(thirty.length()).isEqualTo(31);

        assertThat(SourceLabels.problemOf(thirty)).isNull();
        assertThat(SourceLabels.problemOf(thirty + "가")).isEqualTo("라벨은 30자까지 쓸 수 있습니다: " + thirty + "가");
    }

    @Test
    void lengthIsMeasuredAfterNormalizing() {
        String padded = "   " + "가".repeat(30) + "   ";

        assertThat(SourceLabels.problemsOf(SourceLabels.normalizeAll(List.of(padded)))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "　"})
    void blankIsRejected(String blank) {
        assertThat(SourceLabels.problemsOf(SourceLabels.normalizeAll(List.of(blank)))).containsExactly("빈 라벨은 쓸 수 없습니다");
    }

    @Test
    void nullElementIsRejected() {
        assertThat(SourceLabels.problemsOf(SourceLabels.normalizeAll(Arrays.asList("경제", null))))
                .containsExactly("빈 라벨은 쓸 수 없습니다");
    }

    @ParameterizedTest
    @ValueSource(strings = {"경\u0000제", "경\u0007제", "\u001B[31m"})
    void controlCharactersAreRejected(String label) {
        // NUL은 PostgreSQL이 받지 않아 검사하지 않으면 500이 된다.
        assertThat(SourceLabels.problemOf(SourceLabels.normalize(label))).isEqualTo("라벨에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다");
    }

    @Test
    void atMostTenDistinctLabelsPerSource() {
        List<String> ten = IntStream.rangeClosed(1, 10).mapToObj(i -> "라벨" + i).toList();
        List<String> eleven = new ArrayList<>(ten);
        eleven.add("라벨11");

        assertThat(SourceLabels.problemsOf(SourceLabels.normalizeAll(ten))).isEmpty();
        assertThat(SourceLabels.problemsOf(SourceLabels.normalizeAll(eleven)))
                .containsExactly("라벨은 소스당 10개까지 붙일 수 있습니다 (11개)");
    }

    @Test
    void countIsTakenAfterMergingDuplicates() {
        List<String> tenWithRepeats = new ArrayList<>(IntStream.rangeClosed(1, 10).mapToObj(i -> "라벨" + i).toList());
        tenWithRepeats.add(" 라벨1 ");
        tenWithRepeats.add("라벨2");

        assertThat(SourceLabels.problemsOf(SourceLabels.normalizeAll(tenWithRepeats))).isEmpty();
    }

    @Test
    void sameProblemIsReportedOnce() {
        assertThat(SourceLabels.problemsOf(SourceLabels.normalizeAll(List.of("", " ", "　"))))
                .containsExactly("빈 라벨은 쓸 수 없습니다");
    }

    @Test
    void requireReturnsNormalizedSetOrThrows() {
        assertThat(SourceLabels.require(List.of(" 경제 ", "경제", "IT"))).containsExactly("경제", "IT");
        assertThatThrownBy(() -> SourceLabels.require(List.of("가".repeat(31))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
