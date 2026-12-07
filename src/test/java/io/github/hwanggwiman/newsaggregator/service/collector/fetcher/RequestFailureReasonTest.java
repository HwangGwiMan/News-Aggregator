package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

/**
 * 원인 예외의 종류별 문구. RestClient가 감싼 모양(ResourceAccessException → 원인)을 그대로 만들어 넘긴다.
 * 연결 시간 초과처럼 테스트 서버로 재현하기 어려운 경우도 여기서 본다. 실제 요청은 HttpFetcherTest, HttpRobotsPolicyTest가 본다.
 */
class RequestFailureReasonTest {

    /** RestClient가 붙이는 메시지 모양. 문구에 섞여 나오면 안 된다. */
    private static ResourceAccessException wrapped(Throwable cause) {
        return new ResourceAccessException("I/O error on GET request for \"https://example.com/\": "
                + cause.getMessage(), cause instanceof IOException io ? io : new IOException(cause));
    }

    private static <T extends Throwable> T withCause(T exception, Throwable cause) {
        exception.initCause(cause);
        return exception;
    }

    @Test
    void blockedAddressKeepsItsOwnMessage() {
        assertThat(RequestFailureReason.of(wrapped(new BlockedAddressException("내부 주소라 요청하지 않음: db.internal"))))
                .isEqualTo("내부 주소라 요청하지 않음: db.internal");
    }

    @Test
    void unknownHost() {
        // 우리 주소 검사가 먼저 DNS를 풀 때 (운영 기본값)
        assertThat(RequestFailureReason.of(wrapped(new UnknownHostException("no-such-host.example"))))
                .isEqualTo("호스트를 찾을 수 없음");
        // HttpClient가 직접 풀 때: ConnectException에 싸여 온다. 연결 실패보다 DNS 실패로 알려야 한다.
        assertThat(RequestFailureReason.of(wrapped(withCause(new ConnectException(), new UnresolvedAddressException()))))
                .isEqualTo("호스트를 찾을 수 없음");
    }

    @Test
    void timeouts() {
        // 연결 시간 초과는 HttpTimeoutException의 하위다. 더 구체적인 것을 먼저 본다.
        assertThat(RequestFailureReason.of(wrapped(new HttpConnectTimeoutException("HTTP connect timed out"))))
                .isEqualTo("연결 시간 초과");
        assertThat(RequestFailureReason.of(wrapped(new HttpTimeoutException("Request cancelled"))))
                .isEqualTo("응답 시간 초과");
        assertThat(RequestFailureReason.of(wrapped(new SocketTimeoutException("Read timed out"))))
                .isEqualTo("응답 시간 초과");
    }

    @Test
    void tlsFailure() {
        assertThat(RequestFailureReason.of(wrapped(new SSLHandshakeException("PKIX path building failed"))))
                .isEqualTo("HTTPS 연결 실패 (인증서 등)");
    }

    @Test
    void connectionFailureWithoutMessage() {
        // JDK의 ConnectException은 메시지가 null이다. 이어 붙이면 "null"이 나오던 경우.
        assertThat(RequestFailureReason.of(wrapped(new ConnectException()))).isEqualTo("연결할 수 없음");
    }

    @Test
    void otherFailureShowsOnlyClassNameNotMessage() {
        // 원인 메시지에 섞일 수 있는 내부 정보를 내보내지 않는다
        String reason = RequestFailureReason.of(new ResourceAccessException("I/O error",
                new IOException("connection reset by 10.0.0.5")));

        assertThat(reason).isEqualTo("요청 실패 (IOException)");
    }

    @Test
    void cyclicCauseChainEnds() {
        IOException first = new IOException("a");
        IOException second = new IOException("b", first);
        first.initCause(second);

        assertThat(RequestFailureReason.of(first)).isEqualTo("요청 실패 (IOException)");
    }
}
