package io.github.hwanggwiman.newsaggregator.service.source;

/** 이미 다른 소스가 쓰는 URL로 등록하거나 바꾸려 할 때. API에서는 409가 된다. */
public class DuplicateSourceUrlException extends RuntimeException {

    public DuplicateSourceUrlException(String url) {
        super("이미 등록된 URL: " + url);
    }
}
