package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import java.util.Objects;

/**
 * Fetcher의 출력: 응답 본문을 문자열로 바꾸지 않은 바이트 그대로.
 * 문자 인코딩(예: EUC-KR)은 XML 선언 등 본문 안에 적혀 있는 경우가 많아, 해석은 Adapter가 맡는다.
 *
 * @param body        응답 본문
 * @param contentType 응답의 Content-Type 헤더 (charset 포함 가능), 없으면 null
 */
public record FetchResult(byte[] body, String contentType) {

    public FetchResult {
        Objects.requireNonNull(body, "body");
    }
}
