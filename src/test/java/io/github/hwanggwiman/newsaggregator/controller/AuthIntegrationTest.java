package io.github.hwanggwiman.newsaggregator.controller;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * 인증 규칙: 무엇이 열려 있고 무엇이 로그인이 필요한지, 로그인·로그아웃, CSRF, 로그인 시도 제한.
 * 다른 API 테스트와 달리 {@code LoggedInMockMvc} 없이, 화면이 하듯 쿠키와 헤더를 직접 주고받는다.
 *
 * <p>세션 쿠키(JSESSIONID)는 서블릿 컨테이너가 만들어 MockMvc에는 없다. 그래서 쿠키 속성은 실제 서버(RANDOM_PORT)에
 * HTTP로 요청해 확인한다.
 *
 * <p>시도 제한은 이 컨텍스트 안에서 주소별로 쌓이므로, 로그인에 실패하는 테스트는 각자 다른 주소에서 보낸다({@link #from}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class AuthIntegrationTest {

    private static final String LOGIN = """
            {"username": "tester", "password": "test-password"}""";

    @Autowired
    MockMvcTester mvc;

    @LocalServerPort
    int port;

    /** 테스트마다 다른 주소 (시도 제한이 서로 섞이지 않게). */
    private static RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    private static String uniqueAddress() {
        return "2001:db8:" + Integer.toHexString(UUID.randomUUID().hashCode() & 0xffff) + ":"
                + Integer.toHexString(UUID.randomUUID().hashCode() & 0xffff) + "::1";
    }

    private static String loginBody(String username, String password) {
        return "{\"username\": \"" + username + "\", \"password\": \"" + password + "\"}";
    }

    /** 화면처럼: 쿠키의 CSRF 토큰을 헤더로도 보낸다. */
    private static MockMvcRequestBuilder withCsrf(MockMvcRequestBuilder request, String token) {
        return request.cookie(new Cookie("XSRF-TOKEN", token)).header("X-XSRF-TOKEN", token);
    }

    /** 처음 받은 응답에서 CSRF 토큰 쿠키를 얻는다. */
    private String fetchCsrfToken() {
        MvcTestResult result = mvc.get().uri("/api/auth/me").exchange();
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertThat(cookie).as("첫 응답(401)에도 CSRF 토큰 쿠키가 있어야 한다").isNotNull();
        return cookie.getValue();
    }

    private MvcTestResult login(String token, String body, String address) {
        return withCsrf(mvc.post().uri("/api/auth/login"), token)
                .contentType(MediaType.APPLICATION_JSON).content(body).with(from(address)).exchange();
    }

    private static void assertProblem(MvcTestResult result, HttpStatus status, String detail) {
        assertThat(result).hasStatus(status).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo(detail);
    }

    // --- 무엇이 열려 있나 ---

    @ParameterizedTest
    @ValueSource(strings = {"/api/sources", "/api/items", "/api/labels", "/api/auth/me", "/api/no-such"})
    void apiNeedsLogin(String path) {
        MvcTestResult result = mvc.get().uri(path).exchange();

        assertProblem(result, HttpStatus.UNAUTHORIZED, "로그인이 필요합니다");
        // 로그인 창을 띄우는 Basic 인증 헤더가 없어야 한다 (브라우저가 자체 로그인 창을 띄움)
        assertThat(result).doesNotContainHeader(HttpHeaders.WWW_AUTHENTICATE);
    }

    /**
     * 보안 규칙과 컨트롤러 연결은 모두 경로의 대소문자를 구분한다. 대소문자가 다른 경로는 "/api/**"가 아니라 로그인 없이
     * 지나가지만, 컨트롤러에도 닿지 않아 404다. 컨트롤러 연결이 대소문자를 무시하게 바뀌면 이 테스트가 알려 준다.
     */
    @ParameterizedTest
    @ValueSource(strings = {"/API/sources", "/Api/items"})
    void differentCaseDoesNotReachControllers(String path) {
        assertThat(mvc.get().uri(path).exchange()).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** "로그인 뒤 다시 보낼 요청"을 세션에 저장하지 않는다: 아무 요청마다 7일짜리 세션이 생기지 않게. */
    @Test
    void unauthenticatedRequestsDoNotCreateSessions() {
        MvcTestResult result = mvc.get().uri("/api/sources").exchange();

        assertThat(result.getRequest().getSession(false)).isNull();
    }

    /** 로그인하지 않은 채 바꾸는 요청: CSRF 토큰이 맞으면 401, 없으면 CSRF 검사가 먼저라 403. */
    @Test
    void unauthenticatedChangeIs401WithTokenAnd403Without() {
        String token = fetchCsrfToken();
        String body = "{\"name\": \"x\", \"url\": \"https://example.com/rss\", \"type\": \"RSS\"}";

        assertProblem(withCsrf(mvc.post().uri("/api/sources"), token)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange(),
                HttpStatus.UNAUTHORIZED, "로그인이 필요합니다");
        assertProblem(mvc.post().uri("/api/sources").contentType(MediaType.APPLICATION_JSON).content(body).exchange(),
                HttpStatus.FORBIDDEN, "CSRF 토큰이 없거나 맞지 않습니다. XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 보내세요");
    }

    // --- 로그인 ---

    @Test
    void loginLogoutFlow() {
        String token = fetchCsrfToken();

        MvcTestResult login = login(token, LOGIN, uniqueAddress());

        assertThat(login).hasStatus(HttpStatus.NO_CONTENT);
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        assertThat(session).as("로그인하면 세션이 생긴다").isNotNull();
        String newToken = login.getResponse().getCookie("XSRF-TOKEN").getValue();
        assertThat(newToken).as("로그인하면 CSRF 토큰이 바뀐다").isNotBlank().isNotEqualTo(token);

        MvcTestResult me = mvc.get().uri("/api/auth/me").session(session).exchange();
        assertThat(me).hasStatusOk();
        assertThat(me).bodyJson().extractingPath("$.username").isEqualTo("tester");
        assertThat(mvc.get().uri("/api/sources").session(session).exchange()).hasStatusOk();

        // 브라우저 쿠키가 새 토큰으로 바뀌었으므로, 화면이 기억해 둔 옛 토큰을 헤더로 보내면 403.
        // 쿠키 토큰은 세션에 묶이지 않는다: 쿠키와 헤더가 같기만 하면 통과한다(다른 사이트는 쿠키를 읽지도 쓰지도 못함)
        String invalidSource = "{}";
        assertThat(mvc.post().uri("/api/sources").session(session)
                .cookie(new Cookie("XSRF-TOKEN", newToken)).header("X-XSRF-TOKEN", token)
                .contentType(MediaType.APPLICATION_JSON).content(invalidSource).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        // 새 토큰으로는 된다 (검증 실패 400 = 인증과 CSRF를 통과)
        assertThat(withCsrf(mvc.post().uri("/api/sources"), newToken).session(session)
                .contentType(MediaType.APPLICATION_JSON).content(invalidSource).exchange())
                .hasStatus(HttpStatus.BAD_REQUEST);

        MvcTestResult logout = withCsrf(mvc.post().uri("/api/auth/logout"), newToken).session(session).exchange();

        assertThat(logout).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(session.isInvalid()).isTrue();
        assertThat(logout.getResponse().getCookie("XSRF-TOKEN").getValue())
                .as("로그아웃하면 CSRF 토큰이 바뀐다").isNotBlank().isNotEqualTo(newToken);
    }

    /** 세션 고정 공격 방지: 로그인 전에 쓰던 세션이 있으면 그 ID로는 로그인 상태가 되지 않는다. */
    @Test
    void loginChangesExistingSessionId() {
        String token = fetchCsrfToken();
        MockHttpSession session = new MockHttpSession();
        String before = session.getId();

        MvcTestResult result = withCsrf(mvc.post().uri("/api/auth/login"), token).session(session)
                .contentType(MediaType.APPLICATION_JSON).content(LOGIN).with(from(uniqueAddress())).exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result.getRequest().getSession(false).getId()).isNotEqualTo(before);
    }

    @Test
    void loginWithoutCsrfTokenIs403() {
        MvcTestResult result = mvc.post().uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON).content(LOGIN).with(from(uniqueAddress())).exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    /** 아이디가 틀렸는지 비밀번호가 틀렸는지 알려 주지 않는다. bcrypt는 72바이트까지라 더 긴 비밀번호도 500이 아니라 401. */
    @ParameterizedTest
    @ValueSource(strings = {"tester:wrong-password", "nobody:test-password", "tester:TEST-PASSWORD",
        "tester:test-passwordtest-passwordtest-passwordtest-passwordtest-passwordtest-password"})
    void wrongCredentialsAre401(String credentials) {
        String[] parts = credentials.split(":");

        MvcTestResult result = login(fetchCsrfToken(), loginBody(parts[0], parts[1]), uniqueAddress());

        assertProblem(result, HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 맞지 않습니다");
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    /** 아이디는 대소문자를 구분하지 않는다 (InMemoryUserDetailsManager). 로그인한 이름은 설정에 적은 그대로. */
    @Test
    void usernameIsCaseInsensitive() {
        MvcTestResult login = login(fetchCsrfToken(), loginBody("TESTER", "test-password"), uniqueAddress());

        assertThat(login).hasStatus(HttpStatus.NO_CONTENT);
        MvcTestResult me = mvc.get().uri("/api/auth/me").session((MockHttpSession) login.getRequest().getSession())
                .exchange();
        assertThat(me).bodyJson().extractingPath("$.username").isEqualTo("tester");
    }

    @Test
    void blankFieldsAre400() {
        MvcTestResult result = login(fetchCsrfToken(), loginBody("", " "), uniqueAddress());

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field")
                .asArray().containsExactlyInAnyOrder("username", "password");
    }

    // --- 로그인 시도 제한 ---

    @Test
    void sixthAttemptAfterFiveFailuresIs429EvenWithRightPassword() {
        String token = fetchCsrfToken();
        String address = uniqueAddress();
        for (int i = 0; i < 5; i++) {
            assertThat(login(token, loginBody("tester", "wrong"), address)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        MvcTestResult blocked = login(token, LOGIN, address);

        assertProblem(blocked, HttpStatus.TOO_MANY_REQUESTS, "로그인 시도가 너무 많습니다. 15분 뒤에 다시 시도하세요");
        assertThat(Long.parseLong(blocked.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isBetween(890L, 900L);
        assertThat(blocked.getRequest().getSession(false)).isNull();
        assertThat(login(token, LOGIN, uniqueAddress())).as("다른 곳은 그대로").hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void successResetsFailures() {
        String token = fetchCsrfToken();
        String address = uniqueAddress();
        for (int i = 0; i < 4; i++) {
            login(token, loginBody("tester", "wrong"), address);
        }
        assertThat(login(token, LOGIN, address)).hasStatus(HttpStatus.NO_CONTENT);

        for (int i = 0; i < 5; i++) {
            assertThat(login(token, loginBody("tester", "wrong"), address)).hasStatus(HttpStatus.UNAUTHORIZED);
        }
        assertThat(login(token, LOGIN, address)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
    }

    // --- 로그 ---

    /** 성공·실패는 접속 주소와 함께 남기고, 입력한 아이디·비밀번호는 남기지 않는다 (아이디 칸에 비밀번호를 넣는 실수). */
    @Test
    void loginResultsAreLoggedWithAddressButNotInput(CapturedOutput output) {
        String token = fetchCsrfToken();
        String address = uniqueAddress();

        login(token, loginBody("typed-password-as-name", "wrong-secret-1234"), address);
        login(token, LOGIN, address);

        assertThat(output.getAll())
                .contains("로그인 실패 (주소 " + address + ")", "로그인 성공 (주소 " + address + ")")
                .doesNotContain("typed-password-as-name", "wrong-secret-1234", "test-password");
    }

    // --- 실제 서버: 쿠키 속성, https 뒤 ---

    private final HttpClient http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static String cookieValue(String setCookie) {
        return setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
    }

    private static String setCookie(HttpResponse<?> response, String name) {
        List<String> matches = response.headers().allValues(HttpHeaders.SET_COOKIE).stream()
                .filter(value -> value.startsWith(name + "="))
                .toList();
        assertThat(matches).as("Set-Cookie %s", name).hasSize(1);
        return matches.getFirst();
    }

    /** 실제 서버에서 화면처럼 로그인하고, 로그인 응답을 돌려준다. */
    private HttpResponse<String> loginOverHttp(String... extraHeaders) throws Exception {
        HttpRequest.Builder first = HttpRequest.newBuilder(uri("/api/auth/me"));
        if (extraHeaders.length > 0) {
            first.headers(extraHeaders);
        }
        String token = cookieValue(setCookie(send(first), "XSRF-TOKEN"));
        HttpRequest.Builder login = HttpRequest.newBuilder(uri("/api/auth/login"))
                .header("Content-Type", "application/json")
                .header("Cookie", "XSRF-TOKEN=" + token)
                .header("X-XSRF-TOKEN", token)
                .POST(HttpRequest.BodyPublishers.ofString(LOGIN));
        if (extraHeaders.length > 0) {
            login.headers(extraHeaders);
        }
        HttpResponse<String> response = send(login);
        assertThat(response.statusCode()).isEqualTo(204);
        return response;
    }

    @Test
    void cookieAttributesOverHttp() throws Exception {
        HttpResponse<String> response = loginOverHttp();

        String session = setCookie(response, "JSESSIONID");
        assertThat(session).contains("; Max-Age=604800", "; HttpOnly", "; SameSite=Lax", "; Path=/")
                .as("로컬 http 개발에서도 로그인할 수 있게 http에서는 Secure가 없다").doesNotContain("Secure");
        String csrf = setCookie(response, "XSRF-TOKEN");
        assertThat(csrf).contains("; SameSite=Lax", "; Path=/")
                .as("화면 스크립트가 읽어야 하므로 HttpOnly가 아니다").doesNotContain("HttpOnly", "Secure");
        assertThat(response.headers().firstValue("Strict-Transport-Security")).isEmpty();

        // 받은 세션 쿠키로 로그인 상태 확인
        HttpResponse<String> me = send(HttpRequest.newBuilder(uri("/api/auth/me"))
                .header("Cookie", session.substring(0, session.indexOf(';'))));
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(me.body()).contains("\"username\":\"tester\"");
    }

    /**
     * 운영: Caddy가 https를 끝내고 X-Forwarded-Proto: https를 붙여 넘긴다(앞의 프록시가 loopback·사설망이면 믿음).
     * 그러면 쿠키에 Secure가 붙고 HSTS 헤더가 나간다.
     */
    @Test
    void behindHttpsProxyCookiesAreSecureAndHstsIsSent() throws Exception {
        HttpResponse<String> response = loginOverHttp("X-Forwarded-Proto", "https");

        assertThat(setCookie(response, "JSESSIONID")).contains("; Secure");
        assertThat(setCookie(response, "XSRF-TOKEN")).contains("; Secure");
        assertThat(response.headers().firstValue("Strict-Transport-Security")).isPresent();
    }
}
