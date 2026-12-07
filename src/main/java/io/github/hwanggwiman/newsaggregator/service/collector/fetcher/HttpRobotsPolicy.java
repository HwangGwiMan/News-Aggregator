package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import crawlercommons.robots.BaseRobotRules;
import crawlercommons.robots.SimpleRobotRules;
import crawlercommons.robots.SimpleRobotRules.RobotRulesMode;
import crawlercommons.robots.SimpleRobotRulesParser;
import io.github.hwanggwiman.newsaggregator.config.CollectorRobotsProperties;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 출처(scheme://host:port)의 /robots.txt를 받아 해석하고 메모리에 캐시한다.
 *
 * <p>해석(그룹 고르기, 가장 긴 규칙 우선, 와일드카드 등)은 crawler-commons에 맡기고,
 * 여기서는 정책만 정한다. RFC 9309의 상태 코드별 처리:
 * <ul>
 *   <li>2xx: 내용대로</li>
 *   <li>4xx(404 등): "robots.txt가 없음" = 제한 없음 → 전부 허용</li>
 *   <li>429, 5xx, 연결 실패, 타임아웃, 내부 주소라 막힘: "가져올 수 없음" = 전부 금지. 서버가 아픈 상태에서 페이지를 긁지 않는다</li>
 *   <li>따라가지 못한 리다이렉트(https→http, 5번 초과): "없음"으로 보고 허용 (명세가 허용하는 처리)</li>
 * </ul>
 *
 * <p>캐시: 내용대로/전부 허용 결과만 cacheTtl(기본 24시간) 동안 쓴다. 가져올 수 없던 결과는 캐시하지 않는다.
 * 그 소스는 실패로 기록되어 백오프 뒤 다시 확인하기 때문이다. 재시작하면 캐시는 비지만 한 번 더 받으면 되는 값이다.
 */
@Component
public class HttpRobotsPolicy implements RobotsPolicy {

    private static final Logger log = LoggerFactory.getLogger(HttpRobotsPolicy.class);

    private static final SimpleRobotRules ALLOW_ALL = new SimpleRobotRules(RobotRulesMode.ALLOW_ALL);

    private final RestClient restClient;
    private final CollectorRobotsProperties properties;
    /** crawler-commons는 이름을 소문자로만 받는다(비교는 대소문자 무시). */
    private final List<String> robotNames;
    private final Clock clock;
    private final Map<String, CachedRules> cache = new ConcurrentHashMap<>();

    private record CachedRules(BaseRobotRules rules, Instant expiresAt) {
    }

    /** collectorRestClient: 피드/페이지 수집과 같은 User-Agent, 타임아웃, 리다이렉트, 주소 제한 설정 */
    public HttpRobotsPolicy(RestClient collectorRestClient, CollectorRobotsProperties properties, Clock clock) {
        this.restClient = collectorRestClient;
        this.properties = properties;
        this.robotNames = List.of(properties.agentName().toLowerCase(Locale.ROOT));
        this.clock = clock;
    }

    @Override
    public void check(String url) {
        check(url, false);
    }

    /** 판단은 check와 같다. 메시지에 리다이렉트됐다는 사실과 옮겨 간 주소를 넣는다. */
    @Override
    public void checkRedirect(String redirectedUrl) {
        check(redirectedUrl, true);
    }

    private void check(String url, boolean redirected) {
        if (!properties.enabled()) {
            return;
        }
        URI robotsUri = robotsUri(url);
        // 첫 주소는 사용자가 입력한(= 소스의) URL이라 메시지에 다시 넣지 않는다. 옮겨 간 주소는 처음 보는 주소라 넣는다.
        // 옮겨 간 주소는 상대 사이트가 Location으로 알려 준 공개 정보다(DNS로 풀린 주소가 아님).
        String redirectedUrl = redirected ? url : null;
        if (!rulesFor(robotsUri, redirectedUrl).isAllowed(url)) {
            throw new RobotsDisallowedException(redirected
                    ? "리다이렉트된 주소(" + url + ")를 robots.txt가 허용하지 않음 (" + robotsUri + ")"
                    : "robots.txt가 이 페이지 수집을 허용하지 않음 (" + robotsUri + ")");
        }
    }

    /** 캐시를 비운다. 테스트끼리 같은 포트를 다시 받을 때 이전 결과가 섞이지 않게 하는 데 쓴다. */
    public void clearCache() {
        cache.clear();
    }

    /** robots.txt는 출처마다 하나다: scheme://host[:port]/robots.txt (경로, 쿼리는 상관없음). */
    static URI robotsUri(String url) {
        try {
            URI uri = new URI(url);
            if (uri.getScheme() == null || uri.getHost() == null) {
                throw new RobotsDisallowedException("robots.txt를 확인할 수 없는 URL: " + url);
            }
            return new URI(uri.getScheme().toLowerCase(Locale.ROOT), null, uri.getHost().toLowerCase(Locale.ROOT),
                    uri.getPort(), "/robots.txt", null, null);
        } catch (URISyntaxException e) {
            throw new RobotsDisallowedException("robots.txt를 확인할 수 없는 URL: " + url, e);
        }
    }

    /** @param redirectedUrl 리다이렉트로 옮겨 간 주소를 확인하는 중이면 그 주소, 아니면 null (가져올 수 없을 때 메시지용) */
    private BaseRobotRules rulesFor(URI robotsUri, String redirectedUrl) {
        String key = robotsUri.toString();
        Instant now = clock.instant();
        CachedRules cached = cache.get(key);
        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.rules();
        }
        // 가져올 수 없으면 여기서 예외가 나서 캐시에 넣지 않는다.
        BaseRobotRules rules = fetch(robotsUri, redirectedUrl);
        cache.put(key, new CachedRules(rules, now.plus(properties.cacheTtl())));
        return rules;
    }

    private BaseRobotRules fetch(URI robotsUri, String redirectedUrl) {
        try {
            return restClient.get().uri(robotsUri)
                    .accept(MediaType.TEXT_PLAIN, MediaType.ALL)
                    .exchange((request, response) -> handle(robotsUri, redirectedUrl, response));
        } catch (RobotsDisallowedException e) {
            throw e;
        } catch (RestClientException e) {
            // 연결 실패, 타임아웃, 내부 주소라 막힘(robots.txt로 가는 리다이렉트 포함). 본문 읽기 실패는 handle에서 따로.
            // 명세상 "가져올 수 없음" = 전부 금지. 막힌 리다이렉트를 "따라가지 못한 리다이렉트"(= 허용)로 보지 않는다.
            // RestClient의 메시지 대신 짧은 이유만 남기고, 원인 체인은 그대로 둔다(isBlockedAddress가 봄).
            throw unavailable(robotsUri, redirectedUrl, RequestFailureReason.of(e), e);
        }
    }

    private static RobotsDisallowedException unavailable(URI robotsUri, String redirectedUrl, String reason,
            Throwable cause) {
        String subject = redirectedUrl == null ? "" : "리다이렉트된 주소(" + redirectedUrl + ")의 ";
        return RobotsDisallowedException.unavailable(
                subject + "robots.txt를 가져올 수 없어 수집하지 않음 (" + robotsUri + "): " + reason, cause);
    }

    private BaseRobotRules handle(URI robotsUri, String redirectedUrl, ClientHttpResponse response)
            throws IOException {
        int status = response.getStatusCode().value();
        if (status >= 200 && status < 300) {
            // 앞에서부터 maxSize까지만 읽는다. 그 뒤의 규칙은 무시한다(명세가 허용).
            byte[] body;
            try {
                body = response.getBody().readNBytes(Math.toIntExact(properties.maxSize().toBytes()));
            } catch (IOException e) {
                // 본문을 받다가 끊김(읽기 타임아웃 포함) = 가져올 수 없음
                throw unavailable(robotsUri, redirectedUrl, RequestFailureReason.BODY_INTERRUPTED, e);
            }
            MediaType contentType = response.getHeaders().getContentType();
            BaseRobotRules rules = parse(robotsUri, body, contentType == null ? null : contentType.toString());
            log.info("robots.txt 받음 ({}): {}", robotsUri, describe(rules));
            return rules;
        }
        if (status == 429 || status >= 500) {
            throw unavailable(robotsUri, redirectedUrl, "HTTP " + status, null);
        }
        // 4xx, 그리고 따라가지 못한 3xx: robots.txt가 없는 것으로 본다.
        log.info("robots.txt 없음 ({}): HTTP {} → 전부 허용", robotsUri, status);
        return ALLOW_ALL;
    }

    private BaseRobotRules parse(URI robotsUri, byte[] body, String contentType) {
        // 파서는 경고 수를 세는 상태가 있어 스레드 간에 나눠 쓰지 않고 매번 만든다(가벼운 객체다).
        SimpleRobotRulesParser parser = new SimpleRobotRulesParser();
        // RFC 9309: User-agent 줄은 우리 이름과 정확히(대소문자 무시) 같아야 한다. "News"처럼 앞부분만 같은 줄은 남의 것이다.
        parser.setExactUserAgentMatching(true);
        return parser.parseContent(robotsUri.toString(), body, contentType, robotNames);
    }

    private static String describe(BaseRobotRules rules) {
        if (rules.isAllowAll()) {
            return "전부 허용";
        }
        return rules.isAllowNone() ? "전부 금지" : "일부 제한";
    }
}
