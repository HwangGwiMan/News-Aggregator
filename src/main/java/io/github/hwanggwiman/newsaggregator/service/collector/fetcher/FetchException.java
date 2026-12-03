package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

/** 소스에서 데이터를 가져오지 못했을 때 던진다. 소스 전체의 수집이 실패한다. */
public class FetchException extends RuntimeException {

    private final String url;

    public FetchException(String url, String reason) {
        super("가져오기 실패 [" + url + "]: " + reason);
        this.url = url;
    }

    public FetchException(String url, String reason, Throwable cause) {
        super("가져오기 실패 [" + url + "]: " + reason, cause);
        this.url = url;
    }

    public String getUrl() {
        return url;
    }
}
