package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import java.util.Objects;

/**
 * 200 응답의 내용: 응답 본문을 문자열로 바꾸지 않은 바이트 그대로.
 * 문자 인코딩(예: EUC-KR)은 XML 선언 등 본문 안에 적혀 있는 경우가 많아, 해석은 Adapter가 맡는다.
 *
 * @param body        응답 본문
 * @param contentType 응답의 Content-Type 헤더 (charset 포함 가능), 없으면 null
 * @param validators  응답의 ETag / Last-Modified. 다음 조건부 요청에 쓴다 (없으면 NONE)
 * @param finalUrl    본문을 실제로 받은 주소. 리다이렉트를 따라갔으면 마지막 주소, 아니면 요청한 URL.
 *                    HTML의 상대 링크를 풀 기준이다. 모르면 null (요청한 URL로 본다, {@link #baseUrl(String)})
 */
public record FetchResult(byte[] body, String contentType, CacheValidators validators, String finalUrl) {

    public FetchResult {
        Objects.requireNonNull(body, "body");
        validators = validators == null ? CacheValidators.NONE : validators;
    }

    /** 받은 주소를 모르는 응답. Adapter 테스트처럼 본문만 필요한 곳에서 쓴다. */
    public FetchResult(byte[] body, String contentType, CacheValidators validators) {
        this(body, contentType, validators, null);
    }

    /** 조건부 요청 값도 받은 주소도 없는 응답. */
    public FetchResult(byte[] body, String contentType) {
        this(body, contentType, CacheValidators.NONE, null);
    }

    /** 상대 링크의 기준: 받은 주소, 모르면 요청한 URL. */
    public String baseUrl(String requestedUrl) {
        return finalUrl == null ? requestedUrl : finalUrl;
    }
}
