package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import io.github.hwanggwiman.newsaggregator.config.CollectorHttpProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpFetcher implements Fetcher {

    private final RestClient restClient;
    private final long maxBodySize;

    /** collectorRestClient: config.CollectorHttpConfig에서 타임아웃과 User-Agent를 설정한 RestClient */
    public HttpFetcher(RestClient collectorRestClient, CollectorHttpProperties properties) {
        this.restClient = collectorRestClient;
        this.maxBodySize = properties.maxBodySize().toBytes();
    }

    @Override
    public FetchResult fetch(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new FetchException(url, "잘못된 URL", e);
        }

        try {
            // exchange: 응답 본문을 스트림으로 직접 읽어서, 크기 제한을 넘는 순간 멈출 수 있게 한다.
            return restClient.get().uri(uri).exchange((request, response) -> {
                HttpStatusCode status = response.getStatusCode();
                if (!status.is2xxSuccessful()) {
                    throw new FetchException(url, "HTTP " + status.value());
                }
                // Content-Length가 있으면 본문을 읽기 전에 미리 거른다.
                long contentLength = response.getHeaders().getContentLength();
                if (contentLength > maxBodySize) {
                    throw new FetchException(url, "응답 크기 초과 (" + contentLength + " bytes)");
                }
                MediaType contentType = response.getHeaders().getContentType();
                return new FetchResult(readLimited(url, response.getBody()),
                        contentType == null ? null : contentType.toString());
            });
        } catch (FetchException e) {
            throw e;
        } catch (RestClientException e) {
            // 연결 실패, 타임아웃 등. RestClient는 이를 ResourceAccessException(RestClientException의 하위)으로 감싼다.
            throw new FetchException(url, "요청 실패: " + e.getMessage(), e);
        }
    }

    /** Content-Length가 없거나 틀린 응답도 있으므로, 실제로 읽은 양으로 한 번 더 확인한다. */
    private byte[] readLimited(String url, InputStream body) throws IOException {
        // 제한보다 1바이트 더 읽어 보고, 다 차면 초과로 판단한다.
        byte[] bytes = body.readNBytes(Math.toIntExact(maxBodySize + 1));
        if (bytes.length > maxBodySize) {
            throw new FetchException(url, "응답 크기 초과 (" + maxBodySize + " bytes 넘음)");
        }
        return bytes;
    }
}
