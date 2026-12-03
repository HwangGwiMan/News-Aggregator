package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

/**
 * 정규화할 수 없는 URL일 때 던진다. (형식 오류, http/https가 아닌 scheme, host 없음 등)
 * 수집 파이프라인에서는 이 예외가 난 기사를 건너뛰고 기록만 남긴다.
 */
public class InvalidUrlException extends RuntimeException {

    private final String url;

    public InvalidUrlException(String url, String reason) {
        super("정규화할 수 없는 URL [" + url + "]: " + reason);
        this.url = url;
    }

    public InvalidUrlException(String url, String reason, Throwable cause) {
        super("정규화할 수 없는 URL [" + url + "]: " + reason, cause);
        this.url = url;
    }

    public String getUrl() {
        return url;
    }
}
