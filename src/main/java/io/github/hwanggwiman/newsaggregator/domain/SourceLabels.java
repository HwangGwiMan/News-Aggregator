package io.github.hwanggwiman.newsaggregator.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 소스 라벨의 정리·검사 규칙. 요청 검증(@SourceLabelsFormat, @LabelFormat)과 엔티티(Source)가 같은 함수를 써서
 * 판단이 갈리지 않게 한다. (URL 규칙 Source.isHttpUrl과 같은 방식)
 *
 * <p>정리한 뒤에 검사한다: 앞뒤 공백을 지우고 안쪽 공백을 하나로 줄인 값의 길이를 잰다.
 * 그래서 {@code " 경제 "}와 {@code "경제"}는 같은 라벨이다.
 */
public final class SourceLabels {

    /** DB 컬럼 source_label.label의 길이(varchar(30))와 같다. 문자(코드 포인트) 수. */
    public static final int MAX_LENGTH = 30;

    /** 소스 하나에 붙일 수 있는 개수 (같은 이름을 하나로 친 뒤). */
    public static final int MAX_PER_SOURCE = 10;

    /**
     * 유니코드 공백 전체(검색어 SearchTerms와 같은 기준). Java의 \s는 ASCII 공백만 보므로
     * 붙여 넣은 글에 흔한 줄 바꿈 없는 공백(U+00A0)이나 전각 공백(U+3000)이 남는 것을 막는다.
     */
    private static final Pattern WHITESPACE = Pattern.compile("\\p{IsWhite_Space}+");

    /**
     * 제어 문자(\u0000 등). PostgreSQL 문자열은 NUL을 받지 않아 그대로 두면 400이 아니라 500이 된다.
     * 줄 바꿈·탭은 공백 정리에서 이미 사라지므로 여기 걸리는 것은 그 밖의 제어 문자뿐이다.
     */
    private static final Pattern CONTROL = Pattern.compile("\\p{Cc}");

    private SourceLabels() {
    }

    /** 라벨 하나를 정리한다: 공백을 하나로 줄이고 앞뒤를 지운다. 검사는 하지 않는다 (null이면 null). */
    public static String normalize(String label) {
        return label == null ? null : WHITESPACE.matcher(label).replaceAll(" ").strip();
    }

    /**
     * 정리한 라벨 하나가 규칙에 맞지 않는 이유. 맞으면 null.
     * 요청 검증의 오류 메시지로 그대로 나가므로 사용자가 읽을 문장으로 쓴다.
     */
    public static String problemOf(String normalized) {
        if (normalized == null || normalized.isEmpty()) {
            return "빈 라벨은 쓸 수 없습니다";
        }
        if (CONTROL.matcher(normalized).find()) {
            return "라벨에 제어 문자를 쓸 수 없습니다";
        }
        if (normalized.codePointCount(0, normalized.length()) > MAX_LENGTH) {
            return "라벨은 " + MAX_LENGTH + "자까지 쓸 수 있습니다: " + normalized;
        }
        return null;
    }

    /**
     * 라벨 목록을 정리하고 같은 이름을 하나로 줄인다 (처음 나온 순서 유지). 검사는 하지 않는다.
     * 목록 안의 null은 그대로 null로 남겨 {@link #problemsOf}가 알려 주게 한다.
     */
    public static List<String> normalizeAll(Collection<String> labels) {
        return new ArrayList<>(new LinkedHashSet<>(labels.stream().map(SourceLabels::normalize).toList()));
    }

    /** {@link #normalizeAll}한 목록의 문제들 (없으면 빈 목록). 개수 초과도 여기서 알린다. */
    public static List<String> problemsOf(List<String> normalized) {
        List<String> problems = new ArrayList<>();
        for (String label : normalized) {
            String problem = problemOf(label);
            if (problem != null && !problems.contains(problem)) {
                problems.add(problem);
            }
        }
        if (normalized.size() > MAX_PER_SOURCE) {
            problems.add("라벨은 소스당 " + MAX_PER_SOURCE + "개까지 붙일 수 있습니다 (" + normalized.size() + "개)");
        }
        return problems;
    }

    /**
     * 엔티티용: 정리하고 검사해서 저장할 집합을 돌려준다. 요청 검증을 통과한 값이면 실패하지 않는다 (마지막 방어선).
     *
     * @throws IllegalArgumentException 규칙에 맞지 않을 때
     */
    public static Set<String> require(Collection<String> labels) {
        List<String> normalized = normalizeAll(labels);
        List<String> problems = problemsOf(normalized);
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join(", ", problems));
        }
        return new LinkedHashSet<>(normalized);
    }
}
