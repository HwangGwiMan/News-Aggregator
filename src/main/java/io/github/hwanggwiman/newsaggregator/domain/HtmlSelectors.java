package io.github.hwanggwiman.newsaggregator.domain;

import java.time.DateTimeException;
import java.time.ZoneId;
import org.jsoup.select.QueryParser;
import org.jsoup.select.Selector;

/**
 * HTML 소스에서 기사를 찾는 방법(CSS 선택자). source.html_selectors(jsonb)에 이 record를 JSON으로 바꿔 저장한다.
 *
 * <p>기사 요소 하나(itemSelector)를 찾은 뒤, 나머지 선택자는 그 요소 안에서 찾는다.
 * 비어 있는 선택자는 null로 바꾼다(= 기본값 사용).
 *
 * @param itemSelector        기사 하나를 감싸는 요소. 필수
 * @param linkSelector        기사 링크(href). 없으면 기사 요소 안의 첫 a[href]
 * @param titleSelector       제목. 없으면 링크 요소의 내용
 * @param summarySelector     요약. 없으면 요약 없음
 * @param publishedAtSelector 발행 시각. datetime/content 속성, 없으면 글자에서 ISO-8601 값을 읽는다
 * @param timeZone            시간대가 없는 발행 시각을 해석할 시간대(IANA 이름, 예: Asia/Seoul). 없으면 그런 값은 버린다
 */
public record HtmlSelectors(
        String itemSelector,
        String linkSelector,
        String titleSelector,
        String summarySelector,
        String publishedAtSelector,
        String timeZone) {

    /** 선택자 하나의 최대 길이. 잘못된 입력이 JSON 컬럼을 키우지 않게 한다. */
    public static final int MAX_SELECTOR_LENGTH = 500;

    public HtmlSelectors {
        itemSelector = selector("itemSelector", itemSelector);
        if (itemSelector == null) {
            throw new IllegalArgumentException("itemSelector는 필수");
        }
        linkSelector = selector("linkSelector", linkSelector);
        titleSelector = selector("titleSelector", titleSelector);
        summarySelector = selector("summarySelector", summarySelector);
        publishedAtSelector = selector("publishedAtSelector", publishedAtSelector);
        timeZone = blankToNull(timeZone);
        if (timeZone != null && !isValidTimeZone(timeZone)) {
            throw new IllegalArgumentException("알 수 없는 시간대: " + timeZone);
        }
    }

    /**
     * jsoup이 해석할 수 있고 제어 문자(CSS 공백인 줄 바꿈·탭 제외)가 없는 CSS 선택자인지. 요청 검증(dto.validation.CssSelector)도 이 메서드를 써서
     * API 입력 검사와 엔티티 검사, 실제 수집이 같은 규칙(jsoup 파서)을 따르게 한다.
     */
    public static boolean isValidSelector(String value) {
        if (ControlCharacters.containsExceptCssWhitespace(value)) {
            // jsoup은 속성 값 안의 NUL(a[title=x\u0000])을 문법 오류로 보지 않지만, jsonb가 받지 않아 저장할 때 500이 된다
            return false;
        }
        try {
            QueryParser.parse(value);
            return true;
        } catch (Selector.SelectorParseException | IllegalArgumentException e) {
            return false;
        }
    }

    /** ZoneId.of가 받는 이름인지 (Asia/Seoul, UTC, +09:00 등). */
    public static boolean isValidTimeZone(String value) {
        try {
            ZoneId.of(value);
            return true;
        } catch (DateTimeException e) {
            return false;
        }
    }

    /** 시간대가 없는 발행 시각에 쓸 시간대. 설정이 없으면 null. */
    public ZoneId zone() {
        return timeZone == null ? null : ZoneId.of(timeZone);
    }

    private static String selector(String name, String value) {
        value = blankToNull(value);
        if (value == null) {
            return null;
        }
        if (value.length() > MAX_SELECTOR_LENGTH || !isValidSelector(value)) {
            throw new IllegalArgumentException(name + "가 올바른 CSS 선택자가 아님: " + value);
        }
        return value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
