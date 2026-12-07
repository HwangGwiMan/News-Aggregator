package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import io.github.hwanggwiman.newsaggregator.config.CollectorHttpProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;

@Component
public class HttpFetcher implements Fetcher {

    private final RestClient restClient;
    private final long maxBodySize;

    /** collectorRestClient: config.CollectorHttpConfig에서 타임아웃, User-Agent, 주소 제한을 설정한 RestClient */
    public HttpFetcher(RestClient collectorRestClient, CollectorHttpProperties properties) {
        this.restClient = collectorRestClient;
        this.maxBodySize = properties.maxBodySize().toBytes();
    }

    @Override
    public FetchOutcome fetch(String url, CacheValidators validators, RedirectCheck redirectCheck) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new FetchException(url, "잘못된 URL", e);
        }
        CacheValidators previous = validators == null ? CacheValidators.NONE : validators;

        try {
            // exchange: 응답 본문을 스트림으로 직접 읽어서, 크기 제한을 넘는 순간 멈출 수 있게 한다.
            return restClient.get().uri(uri)
                    .headers(headers -> addConditionalHeaders(headers, previous))
                    // 리다이렉트를 따라가는 인터셉터가 꺼내 쓴다. 여기서 던진 예외는 RestClient가 감싸지 않는다(IOException만 감쌈).
                    .attribute(GuardedRedirectInterceptor.REDIRECT_CHECK_ATTRIBUTE,
                            redirectCheck == null ? RedirectCheck.NONE : redirectCheck)
                    .exchange((request, response) -> handle(url, previous, finalUrl(request, url), response));
        } catch (FetchException e) {
            throw e;
        } catch (RestClientException e) {
            // 연결 실패, 타임아웃, 주소 제한에 막힘 등. RestClient는 이를 ResourceAccessException(RestClientException의 하위)으로
            // 감싸고 영어 문구와 URL을 붙인다. 그 메시지 대신 짧은 이유만 남기고, 원인 체인은 그대로 둔다(isBlockedAddress가 봄).
            throw new FetchException(url, RequestFailureReason.of(e), e);
        }
    }

    /**
     * 리다이렉트를 따라간 뒤 마지막으로 요청한 주소. GuardedRedirectInterceptor가 요청 속성에 남긴다.
     * 인터셉터가 없는 RestClient로 만들었다면 요청한 URL 그대로.
     */
    private static String finalUrl(HttpRequest request, String url) {
        return request.getAttributes().get(GuardedRedirectInterceptor.FINAL_URI_ATTRIBUTE) instanceof URI finalUri
                ? finalUri.toString()
                : url;
    }

    private FetchOutcome handle(String url, CacheValidators previous, String finalUrl,
            ConvertibleClientHttpResponse response) throws IOException {
        HttpStatusCode status = response.getStatusCode();
        if (status.value() == HttpStatus.NOT_MODIFIED.value()) {
            // 조건부 헤더를 보내지 않았는데 온 304는 정상 응답이 아니다.
            if (previous.isEmpty()) {
                throw new FetchException(url, "HTTP 304 (조건부 요청을 보내지 않음)");
            }
            return new FetchOutcome.NotModified();
        }
        if (!status.is2xxSuccessful()) {
            throw new FetchException(url, "HTTP " + status.value());
        }
        HttpHeaders headers = response.getHeaders();
        // Content-Length가 있으면 본문을 읽기 전에 미리 거른다.
        long contentLength = headers.getContentLength();
        if (contentLength > maxBodySize) {
            throw new FetchException(url, "응답 크기 초과 (" + contentLength + " bytes)");
        }
        MediaType contentType = headers.getContentType();
        // 200 응답에 값이 없으면 NONE이 된다. 서버가 더 이상 지원하지 않는 것이므로 저장된 값도 지운다.
        CacheValidators received = new CacheValidators(
                headers.getFirst(HttpHeaders.ETAG), headers.getFirst(HttpHeaders.LAST_MODIFIED));
        return new FetchOutcome.Modified(new FetchResult(readLimited(url, response.getBody()),
                contentType == null ? null : contentType.toString(), received, finalUrl));
    }

    /**
     * 받은 값을 손대지 않고 그대로 돌려보낸다. 약한 ETag(W/"...")도 그대로 보낸다.
     * 둘 다 있으면 둘 다 보낸다. 서버는 If-None-Match를 우선해서 판단한다(RFC 9110).
     */
    private static void addConditionalHeaders(HttpHeaders headers, CacheValidators validators) {
        if (validators.etag() != null) {
            headers.set(HttpHeaders.IF_NONE_MATCH, validators.etag());
        }
        if (validators.lastModified() != null) {
            headers.set(HttpHeaders.IF_MODIFIED_SINCE, validators.lastModified());
        }
    }

    /** Content-Length가 없거나 틀린 응답도 있으므로, 실제로 읽은 양으로 한 번 더 확인한다. */
    private byte[] readLimited(String url, InputStream body) throws IOException {
        // 제한보다 1바이트 더 읽어 보고, 다 차면 초과로 판단한다.
        byte[] bytes;
        try {
            bytes = body.readNBytes(Math.toIntExact(maxBodySize + 1));
        } catch (IOException e) {
            // 본문을 받다가 끊김(읽기 타임아웃 포함). RestClient에 넘기면 "IOException: closed"만 남아 이유를 알 수 없다.
            throw new FetchException(url, RequestFailureReason.BODY_INTERRUPTED, e);
        }
        if (bytes.length > maxBodySize) {
            throw new FetchException(url, "응답 크기 초과 (" + maxBodySize + " bytes 넘음)");
        }
        return bytes;
    }
}
