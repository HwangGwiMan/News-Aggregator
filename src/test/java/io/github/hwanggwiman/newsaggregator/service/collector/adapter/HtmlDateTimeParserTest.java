package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class HtmlDateTimeParserTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2026-12-04T10:00:00+09:00     | 2026-12-04T01:00:00Z",
            "2026-12-04T01:00:00Z          | 2026-12-04T01:00:00Z",
            "2026-12-04T10:00:00.123+09:00 | 2026-12-04T01:00:00.123Z",
            "' 2026-12-04 10:00+09:00 '    | 2026-12-04T01:00:00Z",   // 공백 구분, 앞뒤 공백
    })
    void valuesWithOffsetNeedNoTimeZone(String value, String expected) {
        assertThat(HtmlDateTimeParser.parse(value, null)).isEqualTo(Instant.parse(expected));
        assertThat(HtmlDateTimeParser.parse(value, SEOUL)).isEqualTo(Instant.parse(expected));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2026-12-04T10:00    | 2026-12-04T01:00:00Z",
            "2026-12-04 10:00:30 | 2026-12-04T01:00:30Z",
            "2026-12-04          | 2026-12-03T15:00:00Z",   // 날짜만 있으면 그 시간대의 자정
    })
    void valuesWithoutOffsetUseConfiguredTimeZone(String value, String expected) {
        assertThat(HtmlDateTimeParser.parse(value, SEOUL)).isEqualTo(Instant.parse(expected));
        // 시간대 설정이 없으면 짐작하지 않고 버린다.
        assertThat(HtmlDateTimeParser.parse(value, null)).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "3시간 전", "2026.12.04", "2026년 12월 4일", "Dec 4, 2026", "2026-13-01"})
    void humanReadableOrInvalidValuesGiveNull(String value) {
        assertThat(HtmlDateTimeParser.parse(value, SEOUL)).isNull();
    }
}
