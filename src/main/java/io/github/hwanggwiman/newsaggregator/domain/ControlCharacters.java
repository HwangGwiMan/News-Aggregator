package io.github.hwanggwiman.newsaggregator.domain;

import java.util.regex.Pattern;

/**
 * 사용자 입력 문자열의 제어 문자(U+0000~U+001F, U+007F~U+009F) 검사. 요청 검증과 엔티티가 같은 판단을 쓴다.
 *
 * <p>막는 이유: NUL(U+0000)은 PostgreSQL 문자열·jsonb가 받지 않아 DB까지 가면 400이 아니라 500이 된다.
 * 다른 제어 문자는 저장은 되지만 이름·검색어·선택자에 들어갈 이유가 없고 화면에 보이지 않아 알아보기 어렵다.
 * 그래서 NUL만이 아니라 제어 문자 전체를 막는다. 줄 바꿈·탭을 허용할지는 필드마다 다르다(아래 두 메서드).
 */
public final class ControlCharacters {

    /** 제어 문자 전체 (\p{Cc}). */
    private static final Pattern ANY = Pattern.compile("\\p{Cc}");

    /** CSS 공백(탭, 줄 바꿈, CR, FF)을 뺀 제어 문자. CSS 선택자는 여러 줄로 써도 되는 문법이라 이것들은 허용한다. */
    private static final Pattern EXCEPT_CSS_WHITESPACE = Pattern.compile("[\\p{Cc}&&[^\\t\\n\\r\\f]]");

    private ControlCharacters() {
    }

    /** 제어 문자가 하나라도 있으면 true (null이면 false). 이름·라벨·검색어처럼 한 줄로 쓰는 값에. */
    public static boolean containsAny(String value) {
        return value != null && ANY.matcher(value).find();
    }

    /** CSS 공백이 아닌 제어 문자가 있으면 true (null이면 false). CSS 선택자에. */
    public static boolean containsExceptCssWhitespace(String value) {
        return value != null && EXCEPT_CSS_WHITESPACE.matcher(value).find();
    }
}
