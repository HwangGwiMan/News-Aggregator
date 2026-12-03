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
            Duration.ofSeconds(1), Duration.ofMillis(500), DataSize.ofBytes(MAX_BYTES), "TestAgent/1.0");
    private final RestClient restClient =
            new CollectorHttpConfig().collectorRestClient(RestClient.builder(), properties);
    private final HttpFetcher fetcher = new HttpFetcher(restClient, properties);
    private final TestHttpServer server = new TestHttpServer();

    @AfterEach
    void tearDown() {
        server.close();
    }

    private static byte[] bytes(int size) {
        return "a".repeat(size).getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void returnsBodyBytesAndContentType() {
        byte[] body = "<rss/>".getBytes(StandardCharsets.UTF_8);
        server.respond("/feed", 200, "application/rss+xml; charset=UTF-8", body);

        FetchResult result = fetcher.fetch(server.url("/feed"));

        assertThat(result.body()).isEqualTo(body);
        assertThat(result.contentType()).isEqualTo("application/rss+xml;charset=UTF-8");
    }

    @Test
    void contentTypeIsNullWhenMissing() {
        server.respond("/feed", 200, null, bytes(10));

        assertThat(fetcher.fetch(server.url("/feed")).contentType()).isNull();
    }

    @Test
    void sendsUserAgent() {
        server.handle("/echo", exchange -> TestHttpServer.send(exchange, 200, "text/plain",
                exchange.getRequestHeaders().getFirst("User-Agent").getBytes(StandardCharsets.UTF_8)));

        assertThat(new String(fetcher.fetch(server.url("/echo")).body(), StandardCharsets.UTF_8))
                .isEqualTo("TestAgent/1.0");
    }

    @Test
    void followsRedirect() {
        server.respond("/new", 200, "text/xml", "<moved/>".getBytes(StandardCharsets.UTF_8));
        server.handle("/old", exchange -> {
            exchange.getResponseHeaders().set("Location", server.url("/new"));
            TestHttpServer.send(exchange, 301, null, new byte[0]);
        });

        assertThat(fetcher.fetch(server.url("/old")).body()).asString(StandardCharsets.UTF_8).isEqualTo("<moved/>");
    }

    @Test
    void non2xxStatusFails() {
        server.respond("/missing", 404, "text/plain", bytes(3));
        server.respond("/error", 500, "text/plain", bytes(3));

        assertThatThrownBy(() -> fetcher.fetch(server.url("/missing")))
                .isInstanceOf(FetchException.class).hasMessageContaining("HTTP 404");
        assertThatThrownBy(() -> fetcher.fetch(server.url("/error")))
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
        assertThatThrownBy(() -> fetcher.fetch(server.url("/slow"))).isInstanceOf(FetchException.class);
        // 읽기 타임아웃(0.5초)에서 끊겨야 한다. 서버의 2초를 다 기다리지 않는다.
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1500));
    }

    @Test
    void bodyOfExactlyMaxSizeIsAccepted() {
        server.respond("/max", 200, "text/xml", bytes(MAX_BYTES));

        assertThat(fetcher.fetch(server.url("/max")).body()).hasSize(MAX_BYTES);
    }

    @Test
    void tooLargeBodyWithContentLengthFails() {
        server.respond("/big", 200, "text/xml", bytes(MAX_BYTES + 1));

        assertThatThrownBy(() -> fetcher.fetch(server.url("/big")))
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

        assertThatThrownBy(() -> fetcher.fetch(server.url("/chunked")))
                .isInstanceOf(FetchException.class).hasMessageContaining("크기 초과");
    }

    @Test
    void connectionRefusedFails() {
        String url = server.url("/feed");
        server.close();

        assertThatThrownBy(() -> fetcher.fetch(url)).isInstanceOf(FetchException.class);
    }

    @Test
    void invalidUrlFails() {
        assertThatThrownBy(() -> fetcher.fetch("not a url")).isInstanceOf(FetchException.class);
        assertThatThrownBy(() -> fetcher.fetch(null)).isInstanceOf(FetchException.class);
    }
}
