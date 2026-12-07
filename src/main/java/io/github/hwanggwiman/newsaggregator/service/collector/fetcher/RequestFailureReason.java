package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import javax.net.ssl.SSLException;

/**
 * 요청이 응답을 받지 못하고 실패했을 때(연결 실패, 타임아웃 등) 사용자에게 보여 줄 짧은 이유를 만든다.
 * Fetcher와 robots.txt 확인이 함께 써서 두 경로의 문구가 갈라지지 않게 한다.
 *
 * <p>원인 예외의 <b>메시지</b>는 넣지 않고 <b>종류</b>로 문구를 정한다.
 * <ul>
 *   <li>RestClient의 메시지({@code I/O error on GET request for "URL": ...})는 영어이고 URL이 겹친다</li>
 *   <li>JDK의 {@code ConnectException}은 메시지가 null이라 이어 붙이면 글자 그대로 "null"이 나온다</li>
 *   <li>결과는 미리보기 {@code detail}과 소스의 {@code lastError}로 누구에게나 보이므로, 원인 메시지에 섞일 수 있는
 *       내부 정보(풀린 주소 등)를 내보내지 않는다</li>
 * </ul>
 * 예외 자체는 원인 체인을 그대로 둔 채 감싸야 한다. {@link BlockedAddressException#isCauseOf}가 그것을 본다.
 */
final class RequestFailureReason {

    /**
     * 응답 헤더를 받은 뒤 본문을 읽다가 실패했을 때. 본문을 읽는 곳(Fetcher, robots.txt)이 직접 이 문구로 감싼다.
     *
     * <p>본문을 읽는 중의 읽기 타임아웃은 원인 예외로 알아볼 수 없다: Spring의 JDK 요청 팩토리는 시간이 지나면 본문 스트림을
     * 닫아 버리므로 남는 것은 {@code IOException("closed")}뿐이다. 그래서 종류로 나누지 않고 "받는 중 끊김"으로 알린다.
     */
    static final String BODY_INTERRUPTED = "응답을 받는 중 끊김 (시간 초과 등)";

    private RequestFailureReason() {
    }

    static String of(Throwable failure) {
        // 체인 순서대로 보지 않고 종류별 우선순위로 찾는다: DNS 실패가 ConnectException에 싸여 오고
        // (HttpClient가 직접 풀 때), 연결 시간 초과는 HttpTimeoutException의 하위이기 때문이다.
        BlockedAddressException blocked = find(failure, BlockedAddressException.class);
        if (blocked != null) {
            // 우리 주소 검사가 만든 메시지다. 호스트만 담고 풀린 주소는 넣지 않는다(PublicAddressPolicy).
            return blocked.getMessage();
        }
        // 주소 검사가 먼저 풀면 UnknownHostException, HttpClient가 풀면 ConnectException ← UnresolvedAddressException
        if (has(failure, UnknownHostException.class) || has(failure, UnresolvedAddressException.class)) {
            return "호스트를 찾을 수 없음";
        }
        if (has(failure, HttpConnectTimeoutException.class)) {
            return "연결 시간 초과";
        }
        // 읽기 타임아웃: Spring의 JDK 요청 팩토리는 요청을 취소해 HttpTimeoutException("Request cancelled")을 낸다.
        if (has(failure, HttpTimeoutException.class) || has(failure, SocketTimeoutException.class)) {
            return "응답 시간 초과";
        }
        if (has(failure, SSLException.class)) {
            return "HTTPS 연결 실패 (인증서 등)";
        }
        if (has(failure, ConnectException.class)) {
            return "연결할 수 없음";
        }
        Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
        return "요청 실패 (" + cause.getClass().getSimpleName() + ")";
    }

    private static boolean has(Throwable failure, Class<? extends Throwable> type) {
        return find(failure, type) != null;
    }

    private static <T extends Throwable> T find(Throwable failure, Class<T> type) {
        // 원인이 돌고 도는 체인(A → B → A)이 있어도 멈추도록 깊이를 제한한다.
        Throwable current = failure;
        for (int depth = 0; current != null && depth < 20; depth++) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            current = current.getCause();
        }
        return null;
    }
}
