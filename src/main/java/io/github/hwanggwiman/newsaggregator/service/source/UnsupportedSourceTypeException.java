package io.github.hwanggwiman.newsaggregator.service.source;

import io.github.hwanggwiman.newsaggregator.domain.SourceType;

/** 수집할 Adapter가 아직 없는 유형으로 등록하려 할 때. API에서는 400이 된다. */
public class UnsupportedSourceTypeException extends RuntimeException {

    public UnsupportedSourceTypeException(SourceType type) {
        super("아직 수집할 수 없는 소스 유형: " + type);
    }
}
