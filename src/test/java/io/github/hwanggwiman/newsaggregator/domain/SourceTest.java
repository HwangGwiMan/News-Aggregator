package io.github.hwanggwiman.newsaggregator.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 수집 일정 계산은 엔티티 안에 있어서 DB 없이 검증할 수 있다. */
class SourceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");

    private final Source source = new Source("소스", SourceType.RSS, "https://example.com/rss");

    @Test
    void defaults() {
        assertThat(source.isEnabled()).isTrue();
        assertThat(source.getFetchIntervalMinutes()).isEqualTo(30);
        assertThat(source.getConsecutiveFailures()).isZero();
        assertThat(source.getLastError()).isNull();
    }

    @Test
    void claimPostponesNextFetchByOneInterval() {
        source.claim(NOW);

        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
    }

    @Test
    void successSchedulesNextFetchAfterOneInterval() {
        source.recordSuccess(NOW);

        assertThat(source.getLastFetchedAt()).isEqualTo(NOW);
        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
    }

    @ParameterizedTest(name = "연속 {0}회 실패 → {1}분 뒤")
    @CsvSource({
            "1, 60",
            "2, 120",
            "3, 240",
            "4, 480",
            "5, 960",
            "6, 1440",   // 1920분이 되지만 24시간에서 멈춘다
            "100, 1440", // 아무리 많이 실패해도 오버플로 없이 상한
    })
    void failureDoublesDelayUpTo24Hours(int failures, int expectedMinutes) {
        for (int i = 0; i < failures; i++) {
            source.recordFailure(NOW, "HTTP 500");
        }

        assertThat(source.getConsecutiveFailures()).isEqualTo(failures);
        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Duration.ofMinutes(expectedMinutes)));
        assertThat(source.getLastFetchedAt()).isEqualTo(NOW);
        assertThat(source.getLastError()).isEqualTo("HTTP 500");
    }

    @Test
    void longIntervalIsAlsoCappedAt24Hours() {
        source.changeFetchInterval(Source.MAX_FETCH_INTERVAL_MINUTES);

        source.recordFailure(NOW, "HTTP 500");

        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Source.MAX_BACKOFF));
    }

    @Test
    void successAfterFailuresResets() {
        source.recordFailure(NOW, "HTTP 500");
        source.recordFailure(NOW, "HTTP 500");

        Instant later = NOW.plus(Duration.ofHours(3));
        source.recordSuccess(later);

        assertThat(source.getConsecutiveFailures()).isZero();
        assertThat(source.getLastError()).isNull();
        assertThat(source.getNextFetchAt()).isEqualTo(later.plus(Duration.ofMinutes(30)));
    }

    @ParameterizedTest
    @ValueSource(ints = {Source.MIN_FETCH_INTERVAL_MINUTES, 60, Source.MAX_FETCH_INTERVAL_MINUTES})
    void acceptsIntervalWithinRange(int minutes) {
        source.changeFetchInterval(minutes);

        assertThat(source.getFetchIntervalMinutes()).isEqualTo(minutes);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, Source.MIN_FETCH_INTERVAL_MINUTES - 1, Source.MAX_FETCH_INTERVAL_MINUTES + 1})
    void rejectsIntervalOutOfRange(int minutes) {
        assertThatThrownBy(() -> source.changeFetchInterval(minutes))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
