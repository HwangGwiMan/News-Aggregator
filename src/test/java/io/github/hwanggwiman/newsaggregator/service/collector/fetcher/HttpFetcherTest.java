package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.config.CollectorHttpConfig;
import io.github.hwanggwiman.newsaggregator.config.CollectorHttpProperties;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;
import org.springframework.web.client.RestClient;

/** Spring 컨텍스트 없이, 실제 설정 코드(CollectorHttpConfig)로 만든 RestClient로 테스트 서버에 요청한다. */
class HttpFetcherTest {

    private static final int MAX_BYTES = 1024;

    private final CollectorHttpProperties properties = new CollectorHttpProperties(
            Duration.ofSeconds(1), Duration.ofMillis(500), DataSize.ofBytes(MAX_BYTES), "TestAgent/1.0", true);
    /** 테스트 서버가 127.0.0.1이라 내부 주소를 허용한 정책으로 만든다. 주소 제한은 아래 별도 테스트와 GuardedRedirectInterceptorTest에서 */
    private final RestClient restClient = new CollectorHttpConfig()
            .collectorRestClient(RestClient.builder(), properties, new PublicAddressPolicy(true));
    private final HttpFetcher fetcher = new HttpFetcher(restClient, properties);
    private final TestHttpServer server = new TestHttpServer();

    @AfterEach
    void tearDown() {
        server.close();
    }

    /** 조건부 요청 없이 받는다. 이때는 304가 올 수 없으므로 항상 본문이 있다. */
    private FetchResult fetch(String url) {
        FetchOutcome outcome = fetcher.fetch(url, CacheValidators.NONE);
        assertThat(outcome).isInstanceOf(FetchOutcome.Modified.class);
        return ((FetchOutcome.Modified) outcome).result();
    }

    private static byte[] bytes(int size) {
        return "a".repeat(size).getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void returnsBodyBytesAndContentType() {
        byte[] body = "<rss/>".getBytes(StandardCharsets.UTF_8);
        server.respond("/feed", 200, "application/rss+xml; charset=UTF-8", body);

        FetchResult result = fetch(server.url("/feed"));

        assertThat(result.body()).isEqualTo(body);
        assertThat(result.contentType()).isEqualTo("application/rss+xml;charset=UTF-8");
    }

    @Test
    void contentTypeIsNullWhenMissing() {
        server.respond("/feed", 200, null, bytes(10));

        assertThat(fetch(server.url("/feed")).contentType()).isNull();
    }

    @Test
    void sendsUserAgent() {
        server.handle("/echo", exchange -> TestHttpServer.send(exchange, 200, "text/plain",
                exchange.getRequestHeaders().getFirst("User-Agent").getBytes(StandardCharsets.UTF_8)));

        assertThat(new String(fetch(server.url("/echo")).body(), StandardCharsets.UTF_8))
                .isEqualTo("TestAgent/1.0");
    }

    @Test
    void followsRedirect() {
        server.respond("/new", 200, "text/xml", "<moved/>".getBytes(StandardCharsets.UTF_8));
        server.handle("/old", exchange -> {
            exchange.getResponseHeaders().set("Location", server.url("/new"));
            TestHttpServer.send(exchange, 301, null, new byte[0]);
        });

        assertThat(fetch(server.url("/old")).body()).asString(StandardCharsets.UTF_8).isEqualTo("<moved/>");
    }

    @Test
    void non2xxStatusFails() {
        server.respond("/missing", 404, "text/plain", bytes(3));
        server.respond("/error", 500, "text/plain", bytes(3));

        assertThatThrownBy(() -> fetch(server.url("/missing")))
                .isInstanceOf(FetchException.class).hasMessageContaining("HTTP 404");
        assertThatThrownBy(() -> fetch(server.url("/error")))
                .isInstanceOf(FetchException.class).hasMessageContaining("HTTP 500");
    }

    @Test
    void slowResponseTimesOut() {
        server.handle("/slow", exchange -> {
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            TestHttpServer.send(exchange, 200, "text/xml", bytes(10));
        });

        long start = System.nanoTime();
        assertThatThrownBy(() -> fetch(server.url("/slow"))).isInstanceOf(FetchException.class);
        // 읽기 타임아웃(0.5초)에서 끊겨야 한다. 서버의 2초를 다 기다리지 않는다.
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1500));
    }

    @Test
    void bodyOfExactlyMaxSizeIsAccepted() {
        server.respond("/max", 200, "text/xml", bytes(MAX_BYTES));

        assertThat(fetch(server.url("/max")).body()).hasSize(MAX_BYTES);
    }

    @Test
    void tooLargeBodyWithContentLengthFails() {
        server.respond("/big", 200, "text/xml", bytes(MAX_BYTES + 1));

        assertThatThrownBy(() -> fetch(server.url("/big")))
                .isInstanceOf(FetchException.class).hasMessageContaining("크기 초과");
    }

    @Test
    void tooLargeBodyWithoutContentLengthFails() {
        // Content-Length 없이(chunked) 보내면 헤더로는 크기를 알 수 없다. 읽으면서 막아야 한다.
        server.handle("/chunked", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes(MAX_BYTES * 3));
            }
        });

        assertThatThrownBy(() -> fetch(server.url("/chunked")))
                .isInstanceOf(FetchException.class).hasMessageContaining("크기 초과");
    }

    @Test
    void privateAddressIsBlockedByDefaultPolicy() {
        server.respond("/feed", 200, "text/xml", bytes(10));
        RestClient guarded = new CollectorHttpConfig()
                .collectorRestClient(RestClient.builder(), properties, new PublicAddressPolicy(false));
        HttpFetcher guardedFetcher = new HttpFetcher(guarded, properties);

        // 테스트 서버는 127.0.0.1(loopback)이다. 요청이 나가지 않아야 한다.
        assertThatThrownBy(() -> guardedFetcher.fetch(server.url("/feed"), CacheValidators.NONE))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("내부 주소라 요청하지 않음")
                .hasMessageContaining("127.0.0.1");
        assertThat(server.requestCount()).isZero();
    }

    @Test
    void connectionRefusedFails() {
        String url = server.url("/feed");
        server.close();

        assertThatThrownBy(() -> fetch(url)).isInstanceOf(FetchException.class);
    }

    @Test
    void invalidUrlFails() {
        assertThatThrownBy(() -> fetch("not a url")).isInstanceOf(FetchException.class);
        assertThatThrownBy(() -> fetch(null)).isInstanceOf(FetchException.class);
    }

    // ---- 조건부 요청 ----

    private static final String ETAG = "W/\"v1\"";
    private static final String LAST_MODIFIED = "Wed, 02 Dec 2026 10:00:00 GMT";

    /** 요청에 실린 조건부 헤더를 "If-None-Match|If-Modified-Since" 형식으로 돌려준다. */
    private void echoConditionalHeaders(String path) {
        server.handle(path, exchange -> TestHttpServer.send(exchange, 200, "text/plain",
                (exchange.getRequestHeaders().getFirst("If-None-Match") + "|"
                        + exchange.getRequestHeaders().getFirst("If-Modified-Since"))
                        .getBytes(StandardCharsets.UTF_8)));
    }

    private static String bodyOf(FetchOutcome outcome) {
        assertThat(outcome).isInstanceOf(FetchOutcome.Modified.class);
        return new String(((FetchOutcome.Modified) outcome).result().body(), StandardCharsets.UTF_8);
    }

    @Test
    void sendsStoredValidatorsUnchanged() {
        echoConditionalHeaders("/echo");

        assertThat(bodyOf(fetcher.fetch(server.url("/echo"), new CacheValidators(ETAG, LAST_MODIFIED))))
                .isEqualTo(ETAG + "|" + LAST_MODIFIED);
        assertThat(bodyOf(fetcher.fetch(server.url("/echo"), new CacheValidators(null, LAST_MODIFIED))))
                .isEqualTo("null|" + LAST_MODIFIED);
    }

    @Test
    void sendsNoConditionalHeadersWithoutValidators() {
        echoConditionalHeaders("/echo");

        assertThat(bodyOf(fetcher.fetch(server.url("/echo"), CacheValidators.NONE))).isEqualTo("null|null");
        assertThat(bodyOf(fetcher.fetch(server.url("/echo"), null))).isEqualTo("null|null");
    }

    @Test
    void returnsNotModifiedOn304() {
        // ETag가 같으면 304, 다르면 200을 주는 서버
        server.handle("/feed", exchange -> {
            if (ETAG.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                TestHttpServer.send(exchange, 304, null, new byte[0]);
            } else {
                exchange.getResponseHeaders().set("ETag", ETAG);
                TestHttpServer.send(exchange, 200, "text/xml", bytes(10));
            }
        });

        assertThat(fetcher.fetch(server.url("/feed"), new CacheValidators(ETAG, null)))
                .isEqualTo(new FetchOutcome.NotModified());
        assertThat(fetcher.fetch(server.url("/feed"), new CacheValidators("\"old\"", null)))
                .isInstanceOf(FetchOutcome.Modified.class);
    }

    @Test
    void unexpected304WithoutConditionalRequestFails() {
        server.respond("/feed", 304, null, new byte[0]);

        assertThatThrownBy(() -> fetcher.fetch(server.url("/feed"), CacheValidators.NONE))
                .isInstanceOf(FetchException.class).hasMessageContaining("HTTP 304");
    }

    @Test
    void readsValidatorsFromResponse() {
        server.handle("/feed", exchange -> {
            exchange.getResponseHeaders().set("ETag", ETAG);
            exchange.getResponseHeaders().set("Last-Modified", LAST_MODIFIED);
            TestHttpServer.send(exchange, 200, "text/xml", bytes(10));
        });

        assertThat(fetch(server.url("/feed")).validators()).isEqualTo(new CacheValidators(ETAG, LAST_MODIFIED));
    }

    @Test
    void validatorsAreNoneWhenResponseHasNone() {
        server.respond("/feed", 200, "text/xml", bytes(10));

        assertThat(fetch(server.url("/feed")).validators()).isEqualTo(CacheValidators.NONE);
    }

    @Test
    void tooLongValidatorIsIgnored() {
        server.handle("/feed", exchange -> {
            exchange.getResponseHeaders().set("ETag", "\"" + "a".repeat(CacheValidators.MAX_LENGTH) + "\"");
            exchange.getResponseHeaders().set("Last-Modified", LAST_MODIFIED);
            TestHttpServer.send(exchange, 200, "text/xml", bytes(10));
        });

        assertThat(fetch(server.url("/feed")).validators()).isEqualTo(new CacheValidators(null, LAST_MODIFIED));
    }
}
