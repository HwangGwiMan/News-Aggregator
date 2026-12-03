package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CacheValidatorsTest {

    @Test
    void keepsValuesAsReceived() {
        CacheValidators validators = new CacheValidators("W/\"abc\"", "Wed, 02 Dec 2026 10:00:00 GMT");

        assertThat(validators.etag()).isEqualTo("W/\"abc\"");
        assertThat(validators.lastModified()).isEqualTo("Wed, 02 Dec 2026 10:00:00 GMT");
        assertThat(validators.isEmpty()).isFalse();
    }

    @Test
    void blankValuesBecomeNull() {
        assertThat(new CacheValidators("  ", "")).isEqualTo(CacheValidators.NONE);
        assertThat(CacheValidators.NONE.isEmpty()).isTrue();
    }

    @Test
    void stripsSurroundingWhitespace() {
        assertThat(new CacheValidators(" \"abc\" ", null).etag()).isEqualTo("\"abc\"");
    }

    @Test
    void valuesLongerThanMaxLengthAreDropped() {
        String max = "a".repeat(CacheValidators.MAX_LENGTH);
        String tooLong = max + "a";

        assertThat(new CacheValidators(max, tooLong)).isEqualTo(new CacheValidators(max, null));
    }
}
