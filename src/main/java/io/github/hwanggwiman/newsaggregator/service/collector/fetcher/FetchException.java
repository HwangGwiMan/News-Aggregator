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

    /**
     * 내부 주소라서 요청하지 않은 경우인지 (원인 중에 BlockedAddressException이 있는지).
     * 상대 사이트가 실패한 것이 아니라 우리가 거부한 것이므로, 미리보기 API는 502가 아니라 422로 알린다.
     * 리다이렉트를 따라가다 막힌 경우도 포함한다.
     */
    public boolean isBlockedAddress() {
        for (Throwable cause = getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof BlockedAddressException) {
                return true;
            }
        }
        return false;
    }
}
