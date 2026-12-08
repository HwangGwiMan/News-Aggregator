package io.github.hwanggwiman.newsaggregator.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import io.github.hwanggwiman.newsaggregator.controller.LabelController;
import io.github.hwanggwiman.newsaggregator.dto.LabelResponse;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 화면 파일과 SPA fallback. 정적 파일은 src/test/resources/static/ (배포 이미지에서는 frontend/dist).
 * 컨트롤러가 먼저 고르는지 보려고 실제 컨트롤러 하나(LabelController)를 함께 띄운다.
 *
 * <p>실제 보안 설정으로 돌리고 로그인하지 않는다: 화면은 로그인 화면을 그리기 전에 받아야 하므로 로그인 없이 보여야 한다.
 * API를 부르는 테스트만 로그인한 사용자로 보낸다.
 */
@WebMvcTest(LabelController.class)
@Import({SecurityConfig.class, ClockConfig.class})
class SpaResourceConfigTest {

    private static final String INDEX_MARKER = "<title>test-index</title>";

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    SourceService sourceService;

    private static void assertIndexHtml(MvcTestResult result) {
        assertThat(result).hasStatusOk().hasContentTypeCompatibleWith(MediaType.TEXT_HTML);
        assertThat(result).bodyText().contains(INDEX_MARKER);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, "no-cache");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/sources", "/sources/new", "/sources/12/edit", "/no-such-screen", "/index.html"})
    void screenAddressesGetIndexHtml(String path) {
        assertIndexHtml(mvc.get().uri(path).exchange());
    }

    /**
     * "/"는 Spring Boot의 환영 페이지 처리가 index.html로 forward한다(MockMvc는 forward를 따라가지 않아 대상만 확인).
     * forward된 /index.html은 위 테스트처럼 이 설정이 처리한다.
     */
    @ParameterizedTest
    @ValueSource(strings = {"/", "/?q=경제&label=AI"})
    void rootForwardsToIndexHtml(String uri) {
        MvcTestResult result = mvc.get().uri(uri).exchange();

        assertThat(result).hasStatusOk().hasForwardedUrl("index.html");
    }

    @Test
    void hashedAssetsAreCachedForAYear() {
        MvcTestResult result = mvc.get().uri("/assets/app-abc123.js").exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyText().contains("test-asset");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, "max-age=31536000, public, immutable");
    }

    @Test
    void otherFilesAreRevalidated() {
        MvcTestResult result = mvc.get().uri("/favicon.ico").exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyText().contains("test-favicon");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, "no-cache");
    }

    /** 없는 파일에 index.html을 주면 브라우저가 HTML을 스크립트로 읽는다. */
    @ParameterizedTest
    @ValueSource(strings = {"/assets/missing.js", "/assets/missing", "/missing.js", "/robots.txt", "/sources/logo.png"})
    void missingFilesAre404(String path) {
        MvcTestResult result = mvc.get().uri(path).exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    /** 없는 API는 지금처럼 404 ProblemDetail (화면이 JSON 대신 HTML을 받지 않게). */
    @ParameterizedTest
    @ValueSource(strings = {"/api/no-such", "/api/sources/1/no-such", "/api", "/API/no-such", "/actuator/no-such"})
    void unknownApiIsProblem404(String path) {
        MvcTestResult result = mvc.get().uri(path).with(user("tester")).exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyText().doesNotContain(INDEX_MARKER);
    }

    @Test
    void controllersComeFirst() {
        given(sourceService.findLabels()).willReturn(List.of(new LabelResponse("경제", 1)));

        MvcTestResult result = mvc.get().uri("/api/labels").with(user("tester")).exchange();

        assertThat(result).hasStatusOk().hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(result).bodyJson().extractingPath("$[0].name").isEqualTo("경제");
    }

    /** 인코딩한 ".."은 Spring Security의 방화벽(StrictHttpFirewall)이 리소스 처리 전에 400으로 거부한다. */
    @Test
    void pathTraversalDoesNotEscapeStaticFolder() {
        MvcTestResult result = mvc.get().uri("/%2e%2e/application.yml").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyText().doesNotContain("datasource");
    }
}
