package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

/** 원본 데이터의 형식이 깨져 읽을 수 없을 때 던진다. 소스 전체의 수집이 실패한다. */
public class AdapterException extends RuntimeException {

    /** 형식은 읽었지만 기사를 찾을 수 없을 때처럼 원인 예외가 없는 경우. */
    public AdapterException(String message) {
        super(message);
    }

    public AdapterException(String message, Throwable cause) {
        super(message, cause);
    }
}
