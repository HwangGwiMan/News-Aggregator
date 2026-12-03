package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

/**
 * 조건부 요청에 쓰는 값 한 쌍. 응답의 ETag / Last-Modified 헤더를 받은 그대로 담고,
 * 다음 요청 때 If-None-Match / If-Modified-Since 헤더로 돌려보낸다.
 *
 * <p>빈 문자열과 비정상적으로 긴 값(MAX_LENGTH 초과)은 없는 것(null)으로 본다.
 * 고장 났거나 악의적인 서버가 DB에 큰 문자열을 넣지 못하게 하기 위해서다.
 *
 * @param etag         ETag 헤더 값, 없으면 null
 * @param lastModified Last-Modified 헤더 값, 없으면 null
 */
public record CacheValidators(String etag, String lastModified) {

    /** DB 컬럼 source.etag / source.last_modified의 길이(varchar(1024))와 같다. */
    public static final int MAX_LENGTH = 1024;

    public static final CacheValidators NONE = new CacheValidators(null, null);

    public CacheValidators {
        etag = sanitize(etag);
        lastModified = sanitize(lastModified);
    }

    public boolean isEmpty() {
        return etag == null && lastModified == null;
    }

    private static String sanitize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() || trimmed.length() > MAX_LENGTH ? null : trimmed;
    }
}
