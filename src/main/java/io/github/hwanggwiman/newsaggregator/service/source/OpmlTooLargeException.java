package io.github.hwanggwiman.newsaggregator.service.source;

/** OPML 가져오기: 파일이 최대 크기를 넘음. */
public class OpmlTooLargeException extends RuntimeException {

    public OpmlTooLargeException(int maxBytes) {
        super("OPML 파일이 너무 큽니다 (최대 " + (maxBytes / 1024 / 1024) + "MB)");
    }
}
