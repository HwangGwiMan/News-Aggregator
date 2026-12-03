package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

/** 원본 데이터의 형식이 깨져 읽을 수 없을 때 던진다. 소스 전체의 수집이 실패한다. */
public class AdapterException extends RuntimeException {

    public AdapterException(String message, Throwable cause) {
        super(message, cause);
    }
}
