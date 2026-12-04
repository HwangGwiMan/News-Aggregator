package io.github.hwanggwiman.newsaggregator.dto;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Objects;

/**
 * 기사 목록의 다음 페이지 위치. 앞 페이지 마지막 기사의 (표시 시각, id)이고, 그보다 뒤의 기사부터 가져온다.
 *
 * <p>클라이언트에는 Base64URL 문자열로 감싸서 준다. 클라이언트는 받은 값을 그대로 돌려주기만 하면 되므로,
 * 나중에 안쪽 형식을 바꿔도 프론트를 고치지 않아도 된다.
 */
public record ItemCursor(Instant displayAt, long id) {

    private static final char SEPARATOR = ',';
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    public ItemCursor {
        Objects.requireNonNull(displayAt, "displayAt");
    }

    /** URL에 그대로 넣을 수 있는 문자열 (`+`, `/`, `=` 없음). */
    public String encode() {
        String raw = displayAt.toString() + SEPARATOR + id;
        return ENCODER.encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException 이 서버가 만든 형식이 아닐 때 */
    public static ItemCursor decode(String value) {
        try {
            String raw = new String(DECODER.decode(value), StandardCharsets.UTF_8);
            int sep = raw.lastIndexOf(SEPARATOR);
            if (sep < 0) {
                throw new IllegalArgumentException("구분자 없음");
            }
            return new ItemCursor(Instant.parse(raw.substring(0, sep)), Long.parseLong(raw.substring(sep + 1)));
        } catch (IllegalArgumentException | DateTimeParseException | NullPointerException e) {
            // NumberFormatException, Base64 오류도 IllegalArgumentException이다.
            throw new IllegalArgumentException("잘못된 커서: " + value, e);
        }
    }
}
