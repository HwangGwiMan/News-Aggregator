package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.config.CollectorHttpConfig;
import io.github.hwanggwiman.newsaggregator.config.CollectorHttpProperties;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.unit.DataSize;
import org.springframework.web.client.RestClient;

/**
 * 리다이렉트를 한 단계씩 검사하며 따라가는지, 실제 설정 코드(CollectorHttpConfig)로 만든 RestClient와 테스트 서버로 확인한다.
 *
 * <p>테스트 서버는 127.0.0.1 하나뿐이라 주소로는 "허용/차단"을 나눌 수 없다. 그래서 "어떤 주소를 막을지"를
 * 가짜 정책으로 바꿔 넣는다: 경로가 /blocked로 시작하면 막는다. 주소 판정 자체는 PublicAddressPolicyTest에서 확인한다.
 */
class GuardedRedirectInterceptorTest {

    private final CollectorHttpProperties properties = new CollectorHttpProperties(
            Duration.ofSeconds(1), Duration.ofSeconds(1), DataSize.ofKilobytes(64), "TestAgent/1.0", false);
    private final OutboundAddressPolicy blockPathPrefix = uri -> {
        if (uri.getPath().startsWith("/blocked")) {
            throw new BlockedAddressException("내부 주소라 요청하지 않음: " + uri);
        }
    };
    private final HttpFetcher fetcher = new HttpFetcher(
            new CollectorHttpConfig().collectorRestClient(RestClient.builder(), properties, blockPathPrefix),
            properties);
    private final TestHttpServer server = new TestHttpServer();

    /** /blocked로 들어온 요청 수. 0이어야 "요청이 나가지 않았다"고 말할 수 있다. */
    private final AtomicInteger blockedRequests = new AtomicInteger();

    GuardedRedirectInterceptorTest() {
        server.handle("/blocked", exchange -> {
            blockedRequests.incrementAndGet();
            TestHttpServer.send(exchange, 200, "text/xml", "<secret/>".getBytes(StandardCharsets.UTF_8));
        });
        server.respond("/feed", 200, "text/xml", "<ok/>".getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    private void redirect(String path, int status, String location) {
        server.handle(path, exchange -> {
            if (location != null) {
                exchange.getResponseHeaders().set("Location", location);
            }
            TestHttpServer.send(exchange, status, null, new byte[0]);
        });
    }

    private FetchResult fetchResult(String path) {
        FetchOutcome outcome = fetcher.fetch(server.url(path), CacheValidators.NONE);
        return ((FetchOutcome.Modified) outcome).result();
    }

    private String fetchBody(String path) {
        return new String(fetchResult(path).body(), StandardCharsets.UTF_8);
    }

    @Test
    void blockedAddressIsNotRequested() {
        assertThatThrownBy(() -> fetchBody("/blocked/feed"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("내부 주소라 요청하지 않음");
        assertThat(blockedRequests).hasValue(0);
    }

    @Test
    void redirectToBlockedAddressIsNotFollowed() {
        // 공개 주소가 내부 주소로 보내는 경우. 리다이렉트를 HttpClient가 따라가면 이 검사를 건너뛴다.
        redirect("/old", 302, server.url("/blocked/secret"));

        assertThatThrownBy(() -> fetchBody("/old"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("내부 주소라 요청하지 않음");
        assertThat(blockedRequests).hasValue(0);
    }

    @Test
    void everyHopIsChecked() {
        // 첫 리다이렉트만 검사하면 두 번째에서 빠져나간다.
        redirect("/hop1", 301, "/hop2");
        redirect("/hop2", 302, "/blocked/secret");

        assertThatThrownBy(() -> fetchBody("/hop1")).isInstanceOf(FetchException.class);
        assertThat(blockedRequests).hasValue(0);
    }

    @ParameterizedTest
    @ValueSource(ints = {301, 302, 303, 307, 308})
    void followsAllowedRedirects(int status) {
        redirect("/old", status, server.url("/feed"));

        assertThat(fetchBody("/old")).isEqualTo("<ok/>");
    }

    @ParameterizedTest
    @CsvSource({
            "/news/old, /feed",          // 절대 경로
            "/news/old, ../feed",        // 상대 경로: 지금 주소(/news/old) 기준
            "/news/old, /feed#top",      // fragment는 서버로 보내지 않는다
    })
    void resolvesLocationAgainstCurrentUrl(String path, String location) {
        redirect(path, 302, location);

        assertThat(fetchBody(path)).isEqualTo("<ok/>");
    }

    // ---- 최종 주소: HTML의 상대 링크를 풀 기준 ----

    @Test
    void reportsLastRequestedUrlAfterRedirects() {
        redirect("/news/hop1", 301, "hop2");
        redirect("/news/hop2", 302, "/feed#top");

        // 인터셉터가 요청 속성에 남긴 주소를 Fetcher가 FetchResult로 넘긴다. fragment는 요청하지 않으므로 없다.
        assertThat(fetchResult("/news/hop1").finalUrl()).isEqualTo(server.url("/feed"));
    }

    @Test
    void finalUrlIsRequestedUrlWithoutRedirect() {
        assertThat(fetchResult("/feed").finalUrl()).isEqualTo(server.url("/feed"));
    }

    // ---- 리다이렉트된 주소 확인 (HTML 소스의 robots.txt) ----

    private FetchOutcome fetchWithCheck(String path, RedirectCheck check) {
        return fetcher.fetch(server.url(path), CacheValidators.NONE, check);
    }

    @Test
    void redirectCheckIsCalledBeforeEachHopButNotForFirstUrl() {
        redirect("/news/hop1", 301, "hop2");
        redirect("/news/hop2", 302, "/feed");
        List<String> checked = new ArrayList<>();

        fetchWithCheck("/news/hop1", checked::add);

        // 첫 주소는 부르는 쪽(SourceCollector)이 Fetcher 전에 확인한다
        assertThat(checked).containsExactly(server.url("/news/hop2"), server.url("/feed"));
    }

    @Test
    void redirectCheckIsNotCalledWithoutRedirect() {
        List<String> checked = new ArrayList<>();

        fetchWithCheck("/feed", checked::add);

        assertThat(checked).isEmpty();
    }

    @Test
    void rejectedRedirectTargetIsNotRequestedAndExceptionPassesThrough() {
        AtomicInteger targetRequests = new AtomicInteger();
        server.handle("/private/list", exchange -> {
            targetRequests.incrementAndGet();
            TestHttpServer.send(exchange, 200, "text/html", new byte[0]);
        });
        redirect("/list", 301, "/private/list");

        // RestClient는 IOException만 감싸므로, 확인이 던진 예외가 FetchException으로 바뀌지 않고 그대로 나온다
        assertThatThrownBy(() -> fetchWithCheck("/list", next -> {
            throw new RobotsDisallowedException("robots.txt가 이 페이지 수집을 허용하지 않음");
        })).isInstanceOf(RobotsDisallowedException.class);
        assertThat(targetRequests).hasValue(0);
    }

    @Test
    void addressIsCheckedBeforeRedirectCheck() {
        // 내부 주소로 가는 리다이렉트면 그곳의 robots.txt를 요청하지 않도록 주소 검사가 먼저다
        redirect("/old", 302, "/blocked/secret");
        List<String> checked = new ArrayList<>();

        assertThatThrownBy(() -> fetchWithCheck("/old", checked::add))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("내부 주소라 요청하지 않음");
        assertThat(checked).isEmpty();
    }

    @Test
    void followsUpToFiveRedirects() {
        // /r5 → /r4 → ... → /r1 → /feed: 리다이렉트 5번
        for (int i = 1; i <= 6; i++) {
            redirect("/r" + i, 302, i == 1 ? "/feed" : "/r" + (i - 1));
        }

        assertThat(fetchBody("/r5")).isEqualTo("<ok/>");
        // 6번째는 따라가지 않고 3xx를 그대로 돌려준다 → Fetcher는 실패
        assertThatThrownBy(() -> fetchBody("/r6"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("HTTP 302");
    }

    @Test
    void redirectWithoutLocationIsReturnedAsIs() {
        redirect("/nowhere", 302, null);

        assertThatThrownBy(() -> fetchBody("/nowhere"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("HTTP 302");
    }

    @Test
    void keepsRequestHeadersAcrossRedirect() {
        AtomicReference<String> received = new AtomicReference<>();
        server.handle("/echo", exchange -> {
            received.set(exchange.getRequestHeaders().getFirst("User-Agent") + "|"
                    + exchange.getRequestHeaders().getFirst("If-None-Match"));
            TestHttpServer.send(exchange, 304, null, new byte[0]);
        });
        redirect("/old", 301, "/echo");

        FetchOutcome outcome = fetcher.fetch(server.url("/old"), new CacheValidators("\"v1\"", null));

        assertThat(outcome).isInstanceOf(FetchOutcome.NotModified.class);
        assertThat(received).hasValue("TestAgent/1.0|\"v1\"");
    }

    // ---- 따라갈지 판단 (테스트 서버는 http뿐이라 https 경우는 여기서) ----

    @ParameterizedTest
    @CsvSource({
            "http://a.example/, https://b.example/, true",
            "http://a.example/, http://b.example/, true",
            "https://a.example/, https://b.example/, true",
            "https://a.example/, http://a.example/, false",   // 보안 연결을 낮추지 않는다
            "https://a.example/, HTTP://a.example/, false",
            "http://a.example/, ftp://a.example/, false",
            "http://a.example/, file:/etc/passwd, false",
    })
    void isFollowable(String from, String to, boolean expected) {
        assertThat(GuardedRedirectInterceptor.isFollowable(URI.create(from), URI.create(to))).isEqualTo(expected);
    }
}
