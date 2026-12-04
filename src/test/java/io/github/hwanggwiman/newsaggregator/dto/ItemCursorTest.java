package io.github.hwanggwiman.newsaggregator.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ItemCursorTest {

    @Test
    void decodesWhatItEncoded() {
        // PostgreSQL timestamptz는 마이크로초까지 저장하므로 그 정밀도가 그대로 돌아와야 한다.
        ItemCursor cursor = new ItemCursor(Instant.parse("2026-12-04T01:02:03.123456Z"), 123L);

        assertThat(ItemCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void encodedValueIsUrlSafe() {
        // 여러 값으로 만들어 봐도 URL에서 따로 인코딩해야 하는 문자가 없어야 한다.
        for (long id = 0; id < 300; id++) {
            String encoded = new ItemCursor(Instant.parse("2026-12-04T01:02:03.999999Z").plusSeconds(id), id).encode();

            assertThat(encoded).matches("[A-Za-z0-9_-]+");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not base64!", "%%%", "YWJj" /* "abc": 구분자 없음 */})
    void rejectsGarbage(String value) {
        assertThatThrownBy(() -> ItemCursor.decode(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-04T01:02:03Z,abc", "yesterday,1", ",1", "2026-12-04T01:02:03Z,"})
    void rejectsWellEncodedButInvalidContent(String raw) {
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> ItemCursor.decode(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> ItemCursor.decode(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
