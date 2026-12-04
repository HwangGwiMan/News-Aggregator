package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

/**
 * HTML 페이지의 발행 시각을 읽는다. 기계가 읽을 수 있는 ISO-8601 값만 받는다.
 *
 * <p>"3시간 전", "2026.12.04" 같은 사람용 표기는 사이트마다 달라 읽지 않고 null을 돌려준다
 * (화면에서는 수집 시각으로 대신 보여 준다). 틀린 시각을 저장하는 것보다 시각이 없는 편이 낫다.
 */
final class HtmlDateTimeParser {

    private HtmlDateTimeParser() {
    }

    /**
     * @param zone 시간대가 없는 값(2026-12-04T10:00, 2026-12-04)에 쓸 시간대. null이면 그런 값은 버린다
     *             (서버 시간대나 UTC로 짐작하면 몇 시간씩 틀린 시각이 저장된다)
     */
    static Instant parse(String value, ZoneId zone) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        // HTML의 datetime 값은 날짜와 시각 사이에 T 대신 공백도 허용한다.
        if (text.length() > 10 && text.charAt(10) == ' ') {
            text = text.substring(0, 10) + 'T' + text.substring(11);
        }
        try {
            return OffsetDateTime.parse(text).toInstant();   // 2026-12-04T10:00:00+09:00, ...Z
        } catch (DateTimeParseException ignored) {
            // 시간대가 없는 형식인지 이어서 확인한다.
        }
        if (zone == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(text).atZone(zone).toInstant();
        } catch (DateTimeParseException ignored) {
            // 날짜만 있는 형식인지 이어서 확인한다.
        }
        try {
            return LocalDate.parse(text).atStartOfDay(zone).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
