package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.config.CollectorHttpConfig;
import io.github.hwanggwiman.newsaggregator.config.CollectorHttpProperties;
import io.github.hwanggwiman.newsaggregator.config.CollectorRobotsProperties;
import io.github.hwanggwiman.newsaggregator.support.MutableClock;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.unit.DataSize;
import org.springframework.web.client.RestClient;

/**
 * 테스트 HTTP 서버의 /robots.txt로 상태 코드별 정책, 규칙 해석, 캐시를 확인한다.
 * 규칙 해석 자체는 crawler-commons의 일이지만, 우리 설정(이름, 정확한 이름 일치)으로 기대대로 동작하는지 본다.
 */
class HttpRobotsPolicyTest {

    private static final CollectorHttpProperties HTTP = new CollectorHttpProperties(
            Duration.ofSeconds(2), Duration.ofSeconds(2), DataSize.ofMegabytes(5), "NewsAggregator/0.1 (test)", true);
    private static final CollectorRobotsProperties ROBOTS = new CollectorRobotsProperties(
            true, "NewsAggregator", Duration.ofHours(24), DataSize.ofKilobytes(500));

    private final TestHttpServer server = new TestHttpServer();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-04T00:00:00Z"));
    private final RestClient restClient = new CollectorHttpConfig()
            .collectorRestClient(RestClient.builder(), HTTP, new PublicAddressPolicy(true));
    private final HttpRobotsPolicy policy = new HttpRobotsPolicy(restClient, ROBOTS, clock);

    /** robots.txt 요청 수와 마지막 User-Agent. 응답은 status/body를 바꿔 가며 쓴다. */
    private final AtomicInteger robotsRequests = new AtomicInteger();
    private final AtomicReference<String> userAgent = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicReference<String> body = new AtomicReference<>("");

    HttpRobotsPolicyTest() {
        server.handle("/robots.txt", exchange -> {
            robotsRequests.incrementAndGet();
            userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            TestHttpServer.send(exchange, status.get(), "text/plain; charset=UTF-8",
                    body.get().getBytes(StandardCharsets.UTF_8));
        });
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    private void robots(String content) {
        status.set(200);
        body.set(content);
    }

    private boolean allowed(String path) {
        try {
            policy.check(server.url(path));
            return true;
        } catch (RobotsDisallowedException e) {
            return false;
        }
    }

    // ---- 규칙 해석 ----

    @Test
    void disallowedPathIsRejectedWithRobotsUrlInMessage() {
        robots("""
                User-agent: *
                Disallow: /private
                """);

        assertThat(allowed("/news")).isTrue();
        assertThatThrownBy(() -> policy.check(server.url("/private/list")))
                .isInstanceOf(RobotsDisallowedException.class)
                .hasMessageContaining("허용하지 않음")
                .hasMessageContaining(server.url("/robots.txt"))
                // 규칙이 금지한 것이지 가져오지 못한 것이 아니다 (미리보기에서 422)
                .isInstanceOfSatisfying(RobotsDisallowedException.class, e -> {
                    assertThat(e.isUnavailable()).isFalse();
                    assertThat(e.isBlockedAddress()).isFalse();
                });
        // 같은 User-Agent로 요청해야 사이트가 우리를 알아본다.
        assertThat(userAgent.get()).startsWith("NewsAggregator/");
    }

    // ---- 리다이렉트된 주소 (checkRedirect) ----

    @Test
    void redirectedUrlDisallowedNamesRedirectAndUrl() {
        robots("User-agent: *\nDisallow: /private\n");
        String url = server.url("/private/list");

        // 사용자는 처음 보는 주소이므로 리다이렉트됐다는 사실과 막힌 주소를 넣는다. 판단은 check와 같다.
        assertThatThrownBy(() -> policy.checkRedirect(url))
                .isInstanceOf(RobotsDisallowedException.class)
                .hasMessage("리다이렉트된 주소(" + url + ")를 robots.txt가 허용하지 않음 (" + server.url("/robots.txt") + ")")
                .isInstanceOfSatisfying(RobotsDisallowedException.class, e -> {
                    assertThat(e.isUnavailable()).isFalse();
                    assertThat(e.isBlockedAddress()).isFalse();
                });
        // 첫 주소의 메시지는 그대로 (사용자가 입력한 주소라 다시 넣지 않음)
        assertThatThrownBy(() -> policy.check(url))
                .hasMessage("robots.txt가 이 페이지 수집을 허용하지 않음 (" + server.url("/robots.txt") + ")");
        // 같은 캐시를 쓴다
        assertThat(robotsRequests).hasValue(1);
    }

    @Test
    void redirectedUrlAllowedPasses() {
        robots("User-agent: *\nDisallow: /private\n");

        assertThatCode(() -> policy.checkRedirect(server.url("/news"))).doesNotThrowAnyException();
    }

    @Test
    void redirectedUrlWhoseRobotsTxtIsUnavailableNamesRedirectAndUrl() {
        status.set(503);
        String url = server.url("/news");

        assertThatThrownBy(() -> policy.checkRedirect(url))
                .isInstanceOf(RobotsDisallowedException.class)
                .hasMessage("리다이렉트된 주소(" + url + ")의 robots.txt를 가져올 수 없어 수집하지 않음 ("
                        + server.url("/robots.txt") + "): HTTP 503")
                // 미리보기의 502 판단은 check와 같다
                .isInstanceOfSatisfying(RobotsDisallowedException.class, e -> {
                    assertThat(e.isUnavailable()).isTrue();
                    assertThat(e.isBlockedAddress()).isFalse();
                });
    }

    @Test
    void ourGroupTakesPrecedenceOverWildcardGroup() {
        robots("""
                User-agent: *
                Disallow: /

                User-agent: newsaggregator
                Allow: /news
                Disallow: /
                """);

        // 이름은 대소문자를 가리지 않는다. 우리 그룹이 있으면 * 그룹은 보지 않는다.
        assertThat(allowed("/news/today")).isTrue();
        assertThat(allowed("/other")).isFalse();
    }

    @Test
    void groupForAnotherBotWithSimilarNameDoesNotApply() {
        robots("""
                User-agent: News
                Disallow: /

                User-agent: NewsAggregatorPro
                Disallow: /
                """);

        // 이름이 정확히 같아야 우리 그룹이다(RFC 9309). 앞부분만 같거나 더 긴 이름은 다른 봇이다.
        assertThat(allowed("/news")).isTrue();
    }

    @Test
    void longestMatchingRuleWins() {
        robots("""
                User-agent: *
                Disallow: /news
                Allow: /news/today
                """);

        assertThat(allowed("/news/today")).isTrue();
        assertThat(allowed("/news/archive")).isFalse();
    }

    @Test
    void wildcardsAndQueryStrings() {
        robots("""
                User-agent: *
                Disallow: /*?page=
                Disallow: /*.php$
                """);

        assertThat(allowed("/list")).isTrue();
        assertThat(allowed("/list?page=2")).isFalse();
        assertThat(allowed("/index.php")).isFalse();
        assertThat(allowed("/index.php?x=1")).isTrue(); // $는 경로의 끝
    }

    @Test
    void contentAfterMaxSizeIsIgnored() {
        // 600KiB 주석 뒤의 규칙은 읽지 않는다(앞 500KiB만 해석).
        robots("User-agent: *\n" + "# padding\n".repeat(60_000) + "Disallow: /\n");

        assertThat(allowed("/news")).isTrue();
    }

    // ---- 상태 코드별 정책 ----

    @ParameterizedTest
    @ValueSource(ints = {404, 410, 403})
    void clientErrorMeansNoRobotsTxtAndAllowsAll(int code) {
        status.set(code);

        assertThat(allowed("/anything")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503})
    void serverErrorOrRateLimitDisallowsAll(int code) {
        status.set(code);

        assertThatThrownBy(() -> policy.check(server.url("/news")))
                .isInstanceOf(RobotsDisallowedException.class)
                .hasMessageContaining("가져올 수 없어")
                .hasMessageContaining("HTTP " + code)
                // 상대 서버 문제라 나중에 다시 될 수 있다 (미리보기에서 502)
                .isInstanceOfSatisfying(RobotsDisallowedException.class, e -> {
                    assertThat(e.isUnavailable()).isTrue();
                    assertThat(e.isBlockedAddress()).isFalse();
                });
    }

    @Test
    void unreachableServerDisallowsAll() {
        String url = server.url("/news");
        server.close(); // 연결 거부

        // RestClient의 영어 문구, 겹친 URL, ConnectException의 "null" 없이 짧은 이유만
        assertThatThrownBy(() -> policy.check(url))
                .isInstanceOf(RobotsDisallowedException.class)
                .hasMessage("robots.txt를 가져올 수 없어 수집하지 않음 (" + server.url("/robots.txt") + "): 연결할 수 없음")
                .isInstanceOfSatisfying(RobotsDisallowedException.class, e -> {
                    assertThat(e.isUnavailable()).isTrue();
                    assertThat(e.isBlockedAddress()).isFalse();
                });
    }

    @Test
    void robotsTxtBodyStallingDisallowsAllWithShortReason() {
        CollectorHttpProperties shortRead = new CollectorHttpProperties(
                Duration.ofSeconds(1), Duration.ofMillis(300), DataSize.ofMegabytes(5), "NewsAggregator/0.1 (test)", true);
        HttpRobotsPolicy impatient = new HttpRobotsPolicy(new CollectorHttpConfig()
                .collectorRestClient(RestClient.builder(), shortRead, new PublicAddressPolicy(true)), ROBOTS, clock);
        try (TestHttpServer stalling = new TestHttpServer()) {
            // 헤더는 바로 보내고 본문에서 멈춘다 (읽기 타임아웃)
            stalling.handle("/robots.txt", exchange -> {
                exchange.sendResponseHeaders(200, 0);
                try (var out = exchange.getResponseBody()) {
                    out.write("User-agent: *\n".getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    Thread.sleep(1500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });

            assertThatThrownBy(() -> impatient.check(stalling.url("/news")))
                    .isInstanceOf(RobotsDisallowedException.class)
                    .hasMessage("robots.txt를 가져올 수 없어 수집하지 않음 (" + stalling.url("/robots.txt")
                            + "): 응답을 받는 중 끊김 (시간 초과 등)")
                    .isInstanceOfSatisfying(RobotsDisallowedException.class,
                            e -> assertThat(e.isUnavailable()).isTrue());
        }
    }

    @Test
    void unfollowableRedirectMeansNoRobotsTxtAndAllowsAll() {
        // Location 없는 302: 따라갈 수 없는 리다이렉트 → robots.txt 없음과 같게 본다 (RFC 9309가 허용하는 처리)
        status.set(302);
        body.set("");

        assertThat(allowed("/news")).isTrue();
    }

    @Test
    void blockedAddressDisallowsAll() {
        robots("User-agent: *\nAllow: /\n");
        RestClient guarded = new CollectorHttpConfig()
                .collectorRestClient(RestClient.builder(), HTTP, new PublicAddressPolicy(false));
        HttpRobotsPolicy guardedPolicy = new HttpRobotsPolicy(guarded, ROBOTS, clock);

        // 테스트 서버는 127.0.0.1이다. robots.txt를 요청하지 않고 "가져올 수 없음" = 전부 금지.
        assertThatThrownBy(() -> guardedPolicy.check(server.url("/news")))
                .isInstanceOf(RobotsDisallowedException.class)
                .hasMessage("robots.txt를 가져올 수 없어 수집하지 않음 (" + server.url("/robots.txt")
                        + "): 내부 주소라 요청하지 않음: 127.0.0.1")
                // 미리보기는 이것을 "URL을 고쳐야 함"(422)으로 본다
                .isInstanceOfSatisfying(RobotsDisallowedException.class,
                        e -> assertThat(e.isBlockedAddress()).isTrue());
        assertThat(robotsRequests).hasValue(0);
    }

    @Test
    void redirectToBlockedAddressDisallowsAll() {
        // 따라가지 못한 리다이렉트는 "robots.txt 없음"(허용)이지만, 막힌 주소로 가는 리다이렉트는 "가져올 수 없음"(금지)이다.
        // 허용으로 보면 내부 주소로 보내는 것만으로 robots.txt 확인을 건너뛸 수 있다.
        TestHttpServer redirecting = new TestHttpServer();
        try {
            redirecting.handle("/robots.txt", exchange -> {
                exchange.getResponseHeaders().set("Location", "/internal/robots.txt");
                TestHttpServer.send(exchange, 302, null, new byte[0]);
            });
            redirecting.respond("/internal/robots.txt", 200, "text/plain", new byte[0]);
            OutboundAddressPolicy blockInternalPath = uri -> {
                if (uri.getPath().startsWith("/internal")) {
                    throw new BlockedAddressException("막힘: " + uri);
                }
            };
            RestClient guarded = new CollectorHttpConfig()
                    .collectorRestClient(RestClient.builder(), HTTP, blockInternalPath);
            HttpRobotsPolicy guardedPolicy = new HttpRobotsPolicy(guarded, ROBOTS, clock);

            assertThatThrownBy(() -> guardedPolicy.check(redirecting.url("/news")))
                    .isInstanceOf(RobotsDisallowedException.class)
                    .hasMessageContaining("가져올 수 없어")
                    .isInstanceOfSatisfying(RobotsDisallowedException.class,
                            e -> assertThat(e.isBlockedAddress()).isTrue());
            // /robots.txt 한 번만. /internal/robots.txt로는 요청이 가지 않았다.
            assertThat(redirecting.requestCount()).isEqualTo(1);
        } finally {
            redirecting.close();
        }
    }

    @Test
    void disabledPolicyAllowsWithoutRequest() {
        robots("User-agent: *\nDisallow: /\n");
        HttpRobotsPolicy disabled = new HttpRobotsPolicy(restClient,
                new CollectorRobotsProperties(false, "NewsAggregator", Duration.ofHours(24), DataSize.ofKilobytes(500)),
                clock);

        assertThatCode(() -> disabled.check(server.url("/news"))).doesNotThrowAnyException();
        assertThat(robotsRequests).hasValue(0);
    }

    // ---- 캐시 ----

    @Test
    void robotsTxtIsCachedPerOriginFor24Hours() {
        robots("User-agent: *\nDisallow: /private\n");

        assertThat(allowed("/news")).isTrue();
        assertThat(allowed("/private")).isFalse();
        assertThat(allowed("/other?x=1")).isTrue();
        assertThat(robotsRequests).hasValue(1); // 같은 출처는 한 번만 받는다

        // 그 사이 사이트가 robots.txt를 바꿔도 24시간 동안은 받은 것을 쓴다.
        robots("User-agent: *\nDisallow: /\n");
        clock.advance(Duration.ofHours(24).minusSeconds(1));
        assertThat(allowed("/news")).isTrue();

        clock.advance(Duration.ofSeconds(1));
        assertThat(allowed("/news")).isFalse();
        assertThat(robotsRequests).hasValue(2);
    }

    @Test
    void missingRobotsTxtIsAlsoCached() {
        status.set(404);

        allowed("/a");
        allowed("/b");

        assertThat(robotsRequests).hasValue(1);
    }

    @Test
    void unreachableResultIsNotCached() {
        status.set(503);
        assertThat(allowed("/news")).isFalse();

        // 시간이 지나지 않아도 다음 확인 때 다시 받아 본다(실패한 소스는 백오프로 간격이 늘어난다).
        robots("User-agent: *\nAllow: /\n");
        assertThat(allowed("/news")).isTrue();
        assertThat(robotsRequests).hasValue(2);
    }

    @Test
    void robotsUrlIsPerOrigin() {
        assertThat(HttpRobotsPolicy.robotsUri("HTTPS://Example.com/news/list?page=2#top"))
                .hasToString("https://example.com/robots.txt");
        assertThat(HttpRobotsPolicy.robotsUri("http://example.com:8080/a")).hasToString("http://example.com:8080/robots.txt");
    }
}
