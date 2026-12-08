package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.domain.ControlCharacters;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 기사 검색어: 공백으로 나눈 단어 목록. 모든 단어가 (제목 또는 요약에) 들어 있는 기사를 찾는다.
 *
 * <p>검색은 부분 일치(ILIKE '%단어%')다. 한국어 형태소 분석 없이도 "경제"로 "경제가", "경제부"를 찾는다.
 * 사용자가 입력한 %, _, \는 와일드카드가 아니라 글자 그대로 찾도록 {@link #likePatterns()}에서 이스케이프한다.
 *
 * @param words 비어 있지 않은 단어들 (중복 없음, 최대 {@value #MAX_WORDS}개)
 */
public record SearchTerms(List<String> words) {

    /** 단어 사이 공백을 하나로 줄인 길이(문자 수) 기준. 아주 긴 검색어로 DB에 부담을 주지 않게 한다. */
    public static final int MAX_LENGTH = 100;

    /** 단어 하나마다 조건이 하나씩 붙으므로 개수도 제한한다. */
    public static final int MAX_WORDS = 5;

    /** LIKE 패턴의 이스케이프 문자. 쿼리의 ESCAPE 절과 같아야 한다. */
    public static final char LIKE_ESCAPE = '\\';

    /**
     * 유니코드 공백 전체. Java의 \s는 ASCII 공백만 보므로, 붙여 넣은 글에 흔한 줄 바꿈 없는 공백(U+00A0)이나
     * 전각 공백(U+3000)이 단어에 섞여 검색이 안 되는 것을 막는다.
     */
    private static final Pattern WHITESPACE = Pattern.compile("\\p{IsWhite_Space}+");

    public SearchTerms {
        words = List.copyOf(words);
        if (words.isEmpty() || words.size() > MAX_WORDS) {
            throw new IllegalArgumentException("검색 단어는 1~" + MAX_WORDS + "개여야 함: " + words.size());
        }
        for (String word : words) {
            if (word.isEmpty() || WHITESPACE.matcher(word).find()) {
                throw new IllegalArgumentException("빈 단어나 공백이 든 단어는 쓸 수 없음: '" + word + "'");
            }
            if (ControlCharacters.containsAny(word)) {
                // NUL은 PostgreSQL이 ilike 인자로도 받지 않아 500이 된다 (요청 검증이 먼저 막음)
                throw new IllegalArgumentException("제어 문자가 든 단어는 쓸 수 없음");
            }
        }
        String joined = String.join(" ", words);
        if (joined.codePointCount(0, joined.length()) > MAX_LENGTH) {
            throw new IllegalArgumentException("검색어는 " + MAX_LENGTH + "자까지");
        }
    }

    /**
     * 요청의 검색어를 해석한다.
     *
     * @return 공백뿐이거나 null이면 null (= 검색하지 않음)
     * @throws IllegalArgumentException 단어 수나 길이가 한도를 넘을 때
     */
    public static SearchTerms parse(String query) {
        if (query == null) {
            return null;
        }
        List<String> words = Arrays.stream(WHITESPACE.split(query))
                .filter(word -> !word.isEmpty())
                .distinct()
                .toList();
        return words.isEmpty() ? null : new SearchTerms(words);
    }

    /**
     * 공백으로 나눈 단어에 제어 문자가 있는지. 탭·줄 바꿈은 공백이라 단어 구분자로 쓰이고 여기 걸리지 않는다.
     * 요청 검증이 한도 초과와 다른 메시지를 내려고 따로 묻는다.
     */
    public static boolean containsControlCharacter(String query) {
        return query != null && Arrays.stream(WHITESPACE.split(query)).anyMatch(ControlCharacters::containsAny);
    }

    /** 단어마다 "%단어%" (단어 안의 %, _, \는 이스케이프). */
    public List<String> likePatterns() {
        return words.stream().map(word -> "%" + escapeLike(word) + "%").toList();
    }

    static String escapeLike(String word) {
        // 이스케이프 문자 자신을 먼저 바꿔야 뒤에서 붙인 이스케이프 문자가 다시 바뀌지 않는다.
        String e = String.valueOf(LIKE_ESCAPE);
        return word.replace(e, e + e)
                .replace("%", e + "%")
                .replace("_", e + "_");
    }
}
