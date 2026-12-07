package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.support.HttpRequestWrapper;

/**
 * 수집기의 모든 요청(Fetcher, robots.txt)이 지나가는 인터셉터. 요청할 주소를 검사하고, 리다이렉트를 직접 따라간다.
 *
 * <p>리다이렉트를 HttpClient에 맡기지 않는 이유: HttpClient가 알아서 따라가면 공개 주소가
 * {@code Location: http://127.0.0.1/}로 보내도 우리 코드는 그 사실을 모른다. 그래서 HttpClient는
 * {@code Redirect.NEVER}로 두고, 여기서 한 단계씩 따라가며 매번 {@link OutboundAddressPolicy}로 검사한다.
 *
 * <p>따라가지 않는 3xx(https→http, {@value #MAX_REDIRECTS}번 초과, Location 없음/잘못됨)는 예외 없이 그대로 돌려준다.
 * 받는 쪽이 이미 가진 규칙으로 처리한다: Fetcher는 "HTTP 3xx" 실패, robots.txt는 "따라가지 못한 리다이렉트" = 없음(허용).
 * (HttpClient에 맡기던 때는 Location이 없으면 IOException이 나서 robots.txt가 "가져올 수 없음"이 됐다.
 * 문서화한 규칙과 맞지 않던 부분이라 이쪽으로 맞춘다.)
 *
 * <p>요청 속성 {@link #REDIRECT_CHECK_ATTRIBUTE}에 {@link RedirectCheck}가 있으면, 다음 주소로 가기 전에 주소 검사
 * <b>다음에</b> 부른다(HTML 소스의 robots.txt 확인). 내부 주소는 주소 검사에서 먼저 막히므로 그곳의 robots.txt를 요청하지 않는다.
 * 확인이 던진 예외는 그대로 나간다: RestClient는 IOException만 ResourceAccessException으로 감싸고 그 밖의 예외는 다시 던진다.
 *
 * <p>마지막으로 요청한 주소(리다이렉트가 없으면 처음 주소)는 요청 속성 {@link #FINAL_URI_ATTRIBUTE}에 남긴다.
 * HTML 소스의 상대 링크를 풀 기준이 되기 때문이다. 응답에 담지 않는 이유: RestClient의 {@code exchange}가 받는
 * 응답은 Spring이 한 번 더 감싼 것이라 원래 응답을 꺼낼 수 없다. 반면 요청은 인터셉터가 받은 객체가 그대로
 * {@code exchange}로 넘어가므로(속성 맵도 같은 것), 받는 쪽이 {@code request.getAttributes()}로 읽을 수 있다.
 */
public class GuardedRedirectInterceptor implements ClientHttpRequestInterceptor {

    /** RFC 9309가 robots.txt에 요구하는 최소 횟수. 피드/페이지 수집도 같은 값을 쓴다. */
    static final int MAX_REDIRECTS = 5;

    /** 마지막으로 요청한 주소({@link URI})를 담는 요청 속성 이름. 받는 쪽: {@link HttpFetcher} */
    public static final String FINAL_URI_ATTRIBUTE = GuardedRedirectInterceptor.class.getName() + ".finalUri";

    /** 리다이렉트된 다음 주소를 확인할 {@link RedirectCheck}를 담는 요청 속성 이름. 넣는 쪽: {@link HttpFetcher} */
    public static final String REDIRECT_CHECK_ATTRIBUTE = GuardedRedirectInterceptor.class.getName() + ".redirectCheck";

    private static final Set<Integer> REDIRECT_STATUSES = Set.of(301, 302, 303, 307, 308);

    private final OutboundAddressPolicy addressPolicy;

    public GuardedRedirectInterceptor(OutboundAddressPolicy addressPolicy) {
        this.addressPolicy = addressPolicy;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        addressPolicy.check(request.getURI());
        RedirectCheck redirectCheck = request.getAttributes().get(REDIRECT_CHECK_ATTRIBUTE) instanceof RedirectCheck check
                ? check
                : RedirectCheck.NONE;
        HttpRequest current = request;
        ClientHttpResponse response = execution.execute(current, body);
        for (int redirects = 0; redirects < MAX_REDIRECTS; redirects++) {
            URI next = redirectTarget(current, response);
            if (next == null) {
                break;
            }
            // 검사·확인에서 막혀도 이전 연결이 남지 않게 먼저 닫는다.
            response.close();
            addressPolicy.check(next);
            redirectCheck.check(next.toString());
            current = withUri(current, next);
            // 체인 끝(EndOfChainRequestExecution)은 부를 때마다 넘긴 요청의 URI로 새 요청을 만든다. 헤더도 그대로 옮긴다.
            response = execution.execute(current, body);
        }
        // 따라가지 않은 3xx면 그 3xx를 준 주소가 남는다. 받는 쪽(Fetcher)은 3xx를 실패로 처리하므로 쓰이지 않는다.
        request.getAttributes().put(FINAL_URI_ATTRIBUTE, current.getURI());
        return response;
    }

    /** 따라갈 리다이렉트면 다음 주소, 아니면 null. */
    private static URI redirectTarget(HttpRequest request, ClientHttpResponse response) throws IOException {
        // 수집기는 GET만 쓴다. 본문이 있는 요청을 어떻게 다시 보낼지(303 등)는 다루지 않는다.
        HttpMethod method = request.getMethod();
        if (!HttpMethod.GET.equals(method) && !HttpMethod.HEAD.equals(method)) {
            return null;
        }
        if (!REDIRECT_STATUSES.contains(response.getStatusCode().value())) {
            return null;
        }
        String location = response.getHeaders().getFirst(HttpHeaders.LOCATION);
        if (location == null || location.isBlank()) {
            return null;
        }
        URI next;
        try {
            // 상대 경로(/new, ../new)는 지금 요청한 주소를 기준으로 푼다.
            next = withoutFragment(request.getURI().resolve(location.strip()));
        } catch (IllegalArgumentException e) {
            return null;
        }
        return isFollowable(request.getURI(), next) ? next : null;
    }

    /** http/https만 따라가고, https에서 http로 낮추는 이동은 따라가지 않는다 (JDK Redirect.NORMAL과 같은 규칙). */
    static boolean isFollowable(URI from, URI to) {
        String toScheme = to.getScheme() == null ? null : to.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(toScheme) && !"https".equals(toScheme)) {
            return false;
        }
        if (to.getHost() == null) {
            return false;
        }
        return !("https".equalsIgnoreCase(from.getScheme()) && "http".equals(toScheme));
    }

    /** #fragment는 서버로 보내지 않는 부분이다. */
    private static URI withoutFragment(URI uri) {
        if (uri.getRawFragment() == null) {
            return uri;
        }
        String text = uri.toString();
        return URI.create(text.substring(0, text.indexOf('#')));
    }

    private static HttpRequest withUri(HttpRequest request, URI uri) {
        return new HttpRequestWrapper(request) {
            @Override
            public URI getURI() {
                return uri;
            }
        };
    }
}
