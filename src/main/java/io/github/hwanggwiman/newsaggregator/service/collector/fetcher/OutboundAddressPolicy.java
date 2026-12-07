package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import java.io.IOException;
import java.net.URI;

/**
 * 수집기가 요청을 보내도 되는 주소인지 판단한다 (SSRF 방어).
 *
 * <p>요청을 보내기 직전과, 리다이렉트를 따라가기 직전마다 불린다({@link GuardedRedirectInterceptor}).
 * 막을 때는 {@link BlockedAddressException}을 던진다. 둘 다 IOException이라 RestClient가 연결 실패와 같은
 * 경로({@code ResourceAccessException})로 감싸 준다.
 */
@FunctionalInterface
public interface OutboundAddressPolicy {

    /**
     * @throws BlockedAddressException 요청하면 안 되는 주소
     * @throws java.net.UnknownHostException 호스트를 풀 수 없음 (어차피 연결도 실패하므로 같은 실패로 처리)
     */
    void check(URI uri) throws IOException;
}
