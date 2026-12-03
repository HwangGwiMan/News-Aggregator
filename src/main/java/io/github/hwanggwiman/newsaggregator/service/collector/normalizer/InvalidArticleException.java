package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

/**
 * 저장할 수 없는 기사일 때 던진다.
 * URL 오류(InvalidUrlException)도 이 예외의 cause로 감싸서, 파이프라인은 이 예외 하나만 처리하면 된다.
 */
public class InvalidArticleException extends RuntimeException {

    private final String url;

    public InvalidArticleException(String url, String reason) {
        super("저장할 수 없는 기사 [" + url + "]: " + reason);
        this.url = url;
    }

    public InvalidArticleException(String url, String reason, Throwable cause) {
        super("저장할 수 없는 기사 [" + url + "]: " + reason, cause);
        this.url = url;
    }

    /** 문제가 된 기사의 원본 URL. 기록용이며 null일 수 있다. */
    public String getUrl() {
        return url;
    }
}
