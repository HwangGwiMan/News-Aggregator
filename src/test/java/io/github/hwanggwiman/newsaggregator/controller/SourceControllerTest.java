package io.github.hwanggwiman.newsaggregator.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.hwanggwiman.newsaggregator.config.ClockConfig;
import io.github.hwanggwiman.newsaggregator.config.SecurityConfig;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.FeedDiscoveryRequest;
import io.github.hwanggwiman.newsaggregator.dto.FeedDiscoveryResponse;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewRequest;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewResponse;
import io.github.hwanggwiman.newsaggregator.dto.HtmlSelectorsDto;
import io.github.hwanggwiman.newsaggregator.dto.OpmlImportResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.service.collector.FeedDiscoveryService;
import io.github.hwanggwiman.newsaggregator.service.collector.HtmlPreviewService;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.AdapterException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.BlockedAddressException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsDisallowedException;
import io.github.hwanggwiman.newsaggregator.service.source.DuplicateSourceUrlException;
import io.github.hwanggwiman.newsaggregator.service.source.HtmlSelectorsNotAllowedException;
import io.github.hwanggwiman.newsaggregator.service.source.InvalidOpmlException;
import io.github.hwanggwiman.newsaggregator.service.source.OpmlService;
import io.github.hwanggwiman.newsaggregator.service.source.OpmlTooLargeException;
import io.github.hwanggwiman.newsaggregator.service.source.SourceNotFoundException;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import io.github.hwanggwiman.newsaggregator.service.source.UnsupportedSourceTypeException;
import io.github.hwanggwiman.newsaggregator.support.LoggedInMockMvc;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.client.ResourceAccessException;

/**
 * HTTP 계약(상태 코드, 헤더, JSON 형식, 검증, 오류 형식)만 확인한다.
 * 웹 계층 빈만 띄우고(DB 없음) 서비스는 가짜로 바꿔 끼워서 빠르다. 규칙 자체는 SourceServiceIntegrationTest에서 확인한다.
 */
@WebMvcTest(SourceController.class)
@Import({SecurityConfig.class, ClockConfig.class, LoggedInMockMvc.class})
class SourceControllerTest {

    private static final Instant T0 = Instant.parse("2026-12-04T00:00:00Z");
    private static final SourceResponse RESPONSE = new SourceResponse(
            1L, "내 피드", SourceType.RSS, "https://example.com/rss", null, List.of("경제", "공공"), true, 30,
            T0, null, 0, null, T0, T0);

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    SourceService sourceService;

    @MockitoBean
    HtmlPreviewService htmlPreviewService;

    @MockitoBean
    FeedDiscoveryService feedDiscoveryService;

    @MockitoBean
    OpmlService opmlService;

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult patch(String uri, String json) {
        return mvc.patch().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private static void assertProblem(MvcTestResult result, HttpStatus status) {
        assertThat(result).hasStatus(status).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(status.value());
    }

    @Test
    void createReturns201WithLocationAndBody() {
        given(sourceService.create(any())).willReturn(RESPONSE);

        MvcTestResult result = post("/api/sources",
                """
                {"name": "내 피드", "type": "RSS", "url": "https://example.com/rss"}
                """);

        assertThat(result).hasStatus(HttpStatus.CREATED)
                .headers().hasValue("Location", "http://localhost/api/sources/1");
        assertThat(result).bodyJson().extractingPath("$.id").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo("RSS");
        // 시각은 UTC ISO-8601 문자열
        assertThat(result).bodyJson().extractingPath("$.nextFetchAt").isEqualTo("2026-12-04T00:00:00Z");
        // 내부용 값은 내보내지 않는다
        assertThat(result).bodyJson().doesNotHavePath("$.etag");
        verify(sourceService).create(new SourceCreateRequest("내 피드", SourceType.RSS, "https://example.com/rss", null, null, null));
    }

    @Test
    void createAcceptsKoreanDomainUrl() {
        given(sourceService.create(any())).willReturn(RESPONSE);

        MvcTestResult result = post("/api/sources",
                """
                {"name": "내 피드", "type": "RSS", "url": "https://한글.kr/rss"}
                """);

        // 검증을 통과해 서비스로 넘어간다. punycode 변환과 저장은 서비스/엔티티가 한다 (SourceServiceIntegrationTest)
        assertThat(result).hasStatus(HttpStatus.CREATED);
        verify(sourceService).create(new SourceCreateRequest("내 피드", SourceType.RSS, "https://한글.kr/rss", null, null, null));
    }

    @Test
    void createReportsAllInvalidFieldsAtOnce() {
        MvcTestResult result = post("/api/sources",
                """
                {"name": "  ", "type": "RSS", "url": "ftp://example.com/rss", "fetchIntervalMinutes": 4}
                """);

        assertProblem(result, HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactlyInAnyOrder("name", "url", "fetchIntervalMinutes");
        verifyNoInteractions(sourceService);
    }

    @Test
    void createRequiresNameTypeAndUrl() {
        MvcTestResult result = post("/api/sources", "{}");

        assertProblem(result, HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactlyInAnyOrder("name", "type", "url");
    }

    @Test
    void unknownTypeValueIsBadRequest() {
        MvcTestResult result = post("/api/sources",
                """
                {"name": "내 피드", "type": "PODCAST", "url": "https://example.com/rss"}
                """);

        assertProblem(result, HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("요청 본문을 읽을 수 없습니다");
        verifyNoInteractions(sourceService);
    }

    @Test
    void malformedJsonIsBadRequest() {
        assertProblem(post("/api/sources", "{\"name\": "), HttpStatus.BAD_REQUEST);
    }

    @Test
    void unsupportedTypeIsBadRequest() {
        given(sourceService.create(any())).willThrow(new UnsupportedSourceTypeException(SourceType.API));

        MvcTestResult result = post("/api/sources",
                """
                {"name": "내 피드", "type": "API", "url": "https://example.com/"}
                """);

        assertProblem(result, HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("API");
    }

    // ---- HTML 소스 ----

    @Test
    void createHtmlSourcePassesSelectorsAndReturnsThem() {
        HtmlSelectorsDto selectors = new HtmlSelectorsDto("ul.news > li", "a.headline", null, null, "time", "Asia/Seoul");
        given(sourceService.create(any())).willReturn(new SourceResponse(
                2L, "예제 뉴스", SourceType.HTML, "https://example.com/news", selectors, List.of(), true, 30,
                T0, null, 0, null, T0, T0));

        MvcTestResult result = post("/api/sources",
                """
                {"name": "예제 뉴스", "type": "HTML", "url": "https://example.com/news",
                 "html": {"itemSelector": "ul.news > li", "linkSelector": "a.headline",
                          "publishedAtSelector": "time", "timeZone": "Asia/Seoul"}}
                """);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.html.itemSelector").isEqualTo("ul.news > li");
        assertThat(result).bodyJson().extractingPath("$.html.titleSelector").isNull();
        verify(sourceService).create(
                new SourceCreateRequest("예제 뉴스", SourceType.HTML, "https://example.com/news", null, selectors, null));
    }

    @Test
    void rssResponseHasNullHtml() {
        given(sourceService.find(1L)).willReturn(RESPONSE);

        assertThat(mvc.get().uri("/api/sources/1").exchange()).bodyJson().extractingPath("$.html").isNull();
    }

    private void assertInvalidFields(MvcTestResult result, String... fields) {
        assertProblem(result, HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactlyInAnyOrder((Object[]) fields);
    }

    @Test
    void htmlTypeRequiresSelectors() {
        MvcTestResult result = post("/api/sources",
                """
                {"name": "예제 뉴스", "type": "HTML", "url": "https://example.com/news"}
                """);

        assertInvalidFields(result, "html");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").asString().contains("HTML 소스는");
        verify(sourceService, never()).create(any());
    }

    @Test
    void selectorsAreOnlyForHtmlType() {
        MvcTestResult result = post("/api/sources",
                """
                {"name": "내 피드", "type": "RSS", "url": "https://example.com/rss", "html": {"itemSelector": "li"}}
                """);

        assertInvalidFields(result, "html");
        verify(sourceService, never()).create(any());
    }

    @Test
    void invalidSelectorsAreReportedPerField() {
        MvcTestResult result = post("/api/sources",
                """
                {"name": "예제 뉴스", "type": "HTML", "url": "https://example.com/news",
                 "html": {"itemSelector": "ul >", "linkSelector": "a[href", "titleSelector": "",
                          "timeZone": "Mars/Base"}}
                """);

        // 빈 titleSelector는 "기본값 사용"이라 오류가 아니다.
        assertInvalidFields(result, "html.itemSelector", "html.linkSelector", "html.timeZone");
        verify(sourceService, never()).create(any());
    }

    @Test
    void itemSelectorIsRequired() {
        MvcTestResult result = post("/api/sources",
                """
                {"name": "예제 뉴스", "type": "HTML", "url": "https://example.com/news", "html": {"itemSelector": "  "}}
                """);

        assertInvalidFields(result, "html.itemSelector");
    }

    @Test
    void patchValidatesSelectors() {
        MvcTestResult result = patch("/api/sources/1", """
                {"html": {"itemSelector": "div:has("}}
                """);

        assertInvalidFields(result, "html.itemSelector");
        verify(sourceService, never()).update(any(), any());
    }

    @Test
    void patchSelectorsOnNonHtmlSourceIsBadRequest() {
        given(sourceService.update(any(), any())).willThrow(new HtmlSelectorsNotAllowedException(SourceType.RSS));

        MvcTestResult result = patch("/api/sources/1", """
                {"html": {"itemSelector": "li"}}
                """);

        assertInvalidFields(result, "html");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").asString().contains("RSS");
    }

    @Test
    void duplicateUrlIsConflict() {
        given(sourceService.create(any())).willThrow(new DuplicateSourceUrlException("https://example.com/rss"));

        MvcTestResult result = post("/api/sources",
                """
                {"name": "내 피드", "type": "RSS", "url": "https://example.com/rss"}
                """);

        assertProblem(result, HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("https://example.com/rss");
    }

    @Test
    void listReturnsArray() {
        given(sourceService.findAll()).willReturn(List.of(RESPONSE));

        MvcTestResult result = mvc.get().uri("/api/sources").exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].id").asArray().containsExactly(1);
    }

    @Test
    void getUnknownSourceIsNotFound() {
        given(sourceService.find(99L)).willThrow(new SourceNotFoundException(99L));

        MvcTestResult result = mvc.get().uri("/api/sources/99").exchange();

        assertProblem(result, HttpStatus.NOT_FOUND);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("id=99");
    }

    @Test
    void patchPassesOnlyGivenFields() {
        given(sourceService.update(eq(1L), any())).willReturn(RESPONSE);

        MvcTestResult result = patch("/api/sources/1", """
                {"enabled": false}
                """);

        assertThat(result).hasStatusOk();
        verify(sourceService).update(1L, new SourceUpdateRequest(null, null, null, false, null, null));
    }

    @Test
    void patchValidatesGivenFields() {
        MvcTestResult result = patch("/api/sources/1",
                """
                {"name": "   ", "url": "not a url", "fetchIntervalMinutes": 1441}
                """);

        assertProblem(result, HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactlyInAnyOrder("name", "url", "fetchIntervalMinutes");
        verifyNoInteractions(sourceService);
    }

    // ---- 라벨 ----

    @Test
    void createPassesLabelsAndReturnsThem() {
        given(sourceService.create(any())).willReturn(RESPONSE);

        MvcTestResult result = post("/api/sources",
                """
                {"name": "내 피드", "type": "RSS", "url": "https://example.com/rss", "labels": [" 경제 ", "공공"]}
                """);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.labels").asArray().containsExactly("경제", "공공");
        // 정리(공백 제거·중복 제거)는 엔티티가 한다. 컨트롤러는 받은 그대로 넘긴다
        verify(sourceService).create(new SourceCreateRequest(
                "내 피드", SourceType.RSS, "https://example.com/rss", null, null, List.of(" 경제 ", "공공")));
    }

    @Test
    void responseWithoutLabelsHasEmptyArray() {
        given(sourceService.find(2L)).willReturn(new SourceResponse(
                2L, "라벨 없음", SourceType.RSS, "https://example.com/rss2", null, List.of(), true, 30,
                T0, null, 0, null, T0, T0));

        // null이 아니라 빈 배열: 화면이 null 검사 없이 그릴 수 있게
        assertThat(mvc.get().uri("/api/sources/2").exchange()).bodyJson().extractingPath("$.labels").asArray().isEmpty();
    }

    @Test
    void patchPassesLabelsIncludingEmptyList() {
        given(sourceService.update(eq(1L), any())).willReturn(RESPONSE);

        assertThat(patch("/api/sources/1", """
                {"labels": []}
                """)).hasStatusOk();
        // 빈 목록 = 모두 지움, 필드 없음(null) = 그대로. 둘을 구분해서 넘겨야 한다
        verify(sourceService).update(1L, new SourceUpdateRequest(null, null, null, null, null, List.of()));
    }

    static List<String> invalidLabels() {
        return List.of(
                "[\"" + "가".repeat(31) + "\"]",          // 31자
                "[\"   \"]",                                // 공백뿐
                "[null]",                                     // 목록 안의 null
                "[\"경제\\u0000\"]",                        // 제어 문자(NUL: 그대로 두면 DB에서 500)
                "[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\",\"7\",\"8\",\"9\",\"10\",\"11\"]");  // 11개
    }

    @ParameterizedTest
    @MethodSource("invalidLabels")
    void invalidLabelsAreBadRequestOnCreateAndPatch(String labels) {
        assertInvalidFields(post("/api/sources", """
                {"name": "내 피드", "type": "RSS", "url": "https://example.com/rss", "labels": %s}
                """.formatted(labels)), "labels");
        assertInvalidFields(patch("/api/sources/1", """
                {"labels": %s}
                """.formatted(labels)), "labels");
        verifyNoInteractions(sourceService);
    }

    @Test
    void elevenLabelsCountAfterDeduplication() {
        given(sourceService.update(eq(1L), any())).willReturn(RESPONSE);

        // 정리하면 같은 이름("1"과 " 1 ")은 하나로 쳐서 10개 → 통과
        assertThat(patch("/api/sources/1", """
                {"labels": ["1","2","3","4","5","6","7","8","9","10"," 1 "]}
                """)).hasStatusOk();
    }

    @Test
    void eachLabelProblemIsReportedOnce() {
        MvcTestResult result = patch("/api/sources/1", """
                {"labels": ["", " "]}
                """);

        assertInvalidFields(result, "labels");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").isEqualTo("빈 라벨은 쓸 수 없습니다");
    }

    /**
     * 오류 메시지에 입력한 라벨이 들어간다. 검증 메시지는 템플릿이라 이스케이프하지 않으면 {키}가 메시지 번들 값으로
     * 바뀐다(이 입력은 "must not be null"이 됨). ${식}은 기본 설정에선 그대로지만 설정에 따라 EL로 해석되므로 함께 확인한다.
     */
    @Test
    void labelInErrorMessageIsLiteralNotTemplate() {
        String label = "{jakarta.validation.constraints.NotNull.message} ${1+1} \\\\ 끝" + "가".repeat(10);
        MvcTestResult result = patch("/api/sources/1", """
                {"labels": ["%s"]}
                """.formatted(label));

        assertInvalidFields(result, "labels");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message")
                .isEqualTo("라벨은 30자까지 쓸 수 있습니다: {jakarta.validation.constraints.NotNull.message} ${1+1} \\ 끝"
                        + "가".repeat(10));
    }

    // ---- 제어 문자 (#56) ----

    /** JSON 문자열 안의 이스케이프(\u0000 등)로 보낸다. 자바 문자열에 그대로 넣으면 JSON 문법 오류(400)가 먼저 난다. */
    static List<String> namesWithControlCharacters() {
        return List.of("내\\u0000피드", "벨\\u0007", "두\\n줄", "탭\\t이름");
    }

    @ParameterizedTest
    @MethodSource("namesWithControlCharacters")
    void nameWithControlCharactersIsBadRequest(String jsonName) {
        MvcTestResult created = post("/api/sources", """
                {"name": "%s", "type": "RSS", "url": "https://example.com/rss"}
                """.formatted(jsonName));
        assertInvalidFields(created, "name");
        assertThat(created).bodyJson().extractingPath("$.errors[0].message").asString().contains("제어 문자");

        assertInvalidFields(patch("/api/sources/1", """
                {"name": "%s"}
                """.formatted(jsonName)), "name");
        verifyNoInteractions(sourceService);
    }

    @Test
    void lineBreaksAroundNameAreAccepted() {
        // 붙여 넣으며 딸려 온 앞뒤 줄 바꿈은 저장할 때 지우므로(서비스의 strip) 받아 준다
        given(sourceService.create(any())).willReturn(RESPONSE);

        assertThat(post("/api/sources", """
                {"name": "\\n내 피드\\r\\n", "type": "RSS", "url": "https://example.com/rss"}
                """)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void selectorWithControlCharacterIsBadRequestWithItsOwnMessage() {
        // 속성 값 안의 NUL은 jsoup 문법 검사를 통과해 jsonb 저장에서 500이 되던 경우
        MvcTestResult result = post("/api/sources", """
                {"name": "예제 뉴스", "type": "HTML", "url": "https://example.com/news",
                 "html": {"itemSelector": "li", "titleSelector": "a[title=x\\u0000]"}}
                """);

        assertInvalidFields(result, "html.titleSelector");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").asString().contains("제어 문자");
        verifyNoInteractions(sourceService);
    }

    @Test
    void selectorOnSeveralLinesIsAccepted() {
        given(sourceService.create(any())).willReturn(RESPONSE);

        assertThat(post("/api/sources", """
                {"name": "예제 뉴스", "type": "HTML", "url": "https://example.com/news",
                 "html": {"itemSelector": "ul.news >\\n\\tli"}}
                """)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void fetchNowIsAccepted() {
        given(sourceService.fetchNow(1L)).willReturn(RESPONSE);

        assertThat(mvc.post().uri("/api/sources/1/fetch-now").exchange()).hasStatus(HttpStatus.ACCEPTED);
    }

    @Nested
    class HtmlPreview {

        private static final String URI = "/api/sources/html-preview";
        private static final String VALID = """
                {"url": "https://example.com/news", "html": {"itemSelector": "ul.news > li", "timeZone": "Asia/Seoul"}}
                """;

        @Test
        void returns200WithPreview() {
            given(htmlPreviewService.preview(any())).willReturn(new HtmlPreviewResponse(
                    "https://www.example.com/news/", 4, 200, 3,
                    List.of(new HtmlPreviewResponse.Article(1, "첫 기사", "https://example.com/news/1", null,
                            Instant.parse("2026-12-04T01:00:00Z"))),
                    1,
                    List.of(new HtmlPreviewResponse.Skipped(3, null, "URL 오류 (비어 있음)"))));

            MvcTestResult result = post(URI, VALID);

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().isLenientlyEqualTo("""
                    {"finalUrl": "https://www.example.com/news/",
                     "matchedCount": 4, "maxItems": 200, "articleCount": 3, "skippedCount": 1,
                     "articles": [{"position": 1, "title": "첫 기사", "url": "https://example.com/news/1",
                                   "summary": null, "publishedAt": "2026-12-04T01:00:00Z"}],
                     "skipped": [{"position": 3, "url": null, "reason": "URL 오류 (비어 있음)"}]}
                    """);
            verify(htmlPreviewService).preview(new HtmlPreviewRequest("https://example.com/news",
                    new HtmlSelectorsDto("ul.news > li", null, null, null, null, "Asia/Seoul")));
        }

        @Test
        void urlAndSelectorsAreRequired() {
            assertInvalidFields(post(URI, "{}"), "url", "html");
            verifyNoInteractions(htmlPreviewService);
        }

        @Test
        void validatesLikeRegistration() {
            MvcTestResult result = post(URI, """
                    {"url": "ftp://example.com/news", "html": {"itemSelector": "ul >", "timeZone": "Mars/Base"}}
                    """);

            assertInvalidFields(result, "url", "html.itemSelector", "html.timeZone");
            verifyNoInteractions(htmlPreviewService);
        }

        @Test
        void selectorWithControlCharacterIsBadRequestLikeRegistration() {
            // 미리보기는 저장하지 않아 500은 아니었지만, 등록과 같은 검증을 써서 "미리보기는 되는데 등록은 안 됨"이 없게 한다
            assertInvalidFields(post(URI, """
                    {"url": "https://example.com/news", "html": {"itemSelector": "li", "linkSelector": "a[href=\\u0000]"}}
                    """), "html.linkSelector");
            verifyNoInteractions(htmlPreviewService);
        }

        @Test
        void noMatchingItemsIsUnprocessable() {
            given(htmlPreviewService.preview(any())).willThrow(new AdapterException("기사 선택자에 맞는 요소가 없음 (li)"));

            MvcTestResult result = post(URI, VALID);

            assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT);
            assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("기사 선택자에 맞는 요소가 없음 (li)");
        }

        @Test
        void robotsDisallowedIsUnprocessable() {
            given(htmlPreviewService.preview(any())).willThrow(new RobotsDisallowedException("robots.txt가 허용하지 않음"));

            assertProblem(post(URI, VALID), HttpStatus.UNPROCESSABLE_CONTENT);
        }

        @Test
        void robotsTxtUnavailableIsBadGateway() {
            // 상대 서버가 robots.txt에 5xx 등으로 답함: 명세상 전부 금지지만 입력 문제가 아니라 상대 사이트 문제
            given(htmlPreviewService.preview(any())).willThrow(RobotsDisallowedException.unavailable(
                    "robots.txt를 가져올 수 없어 수집하지 않음 (https://example.com/robots.txt): HTTP 503"));

            MvcTestResult result = post(URI, VALID);

            assertProblem(result, HttpStatus.BAD_GATEWAY);
            assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("HTTP 503");
        }

        @Test
        void robotsTxtBlockedAddressIsUnprocessable() {
            // robots.txt를 "가져올 수 없음"이지만 원인이 내부 주소라면 URL을 고쳐야 하는 경우다
            BlockedAddressException blocked = new BlockedAddressException("내부 주소라 요청하지 않음: example.com");
            given(htmlPreviewService.preview(any())).willThrow(RobotsDisallowedException.unavailable(
                    "robots.txt를 가져올 수 없어 수집하지 않음", new ResourceAccessException("I/O error", blocked)));

            assertProblem(post(URI, VALID), HttpStatus.UNPROCESSABLE_CONTENT);
        }

        @Test
        void fetchFailureIsBadGatewayWithBody() {
            given(htmlPreviewService.preview(any())).willThrow(new FetchException("https://example.com/news", "HTTP 404"));

            MvcTestResult result = post(URI, VALID);

            // 본문(ProblemDetail)이 있어서, 화면은 Vite 프록시가 내는 "서버 연결 불가" 502와 구분할 수 있다.
            assertProblem(result, HttpStatus.BAD_GATEWAY);
            assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("HTTP 404");
        }

        @Test
        void blockedAddressIsUnprocessableNotBadGateway() {
            // HttpFetcher가 던지는 모양 그대로: FetchException ← ResourceAccessException ← BlockedAddressException
            BlockedAddressException blocked = new BlockedAddressException("내부 주소라 요청하지 않음: example.com");
            given(htmlPreviewService.preview(any())).willThrow(new FetchException("https://example.com/news",
                    blocked.getMessage(), new ResourceAccessException("I/O error", blocked)));

            assertProblem(post(URI, VALID), HttpStatus.UNPROCESSABLE_CONTENT);
        }
    }

    @Nested
    class FeedDiscovery {

        private static final String URI = "/api/sources/feed-discovery";

        @Test
        void returns200WithCandidates() {
            given(feedDiscoveryService.discover(any())).willReturn(new FeedDiscoveryResponse(
                    "https://www.example.com/",
                    List.of(new FeedDiscoveryResponse.Feed("https://www.example.com/rss", "전체 기사",
                                    FeedDiscoveryResponse.FeedType.RSS, null),
                            new FeedDiscoveryResponse.Feed("https://www.example.com/atom", null,
                                    FeedDiscoveryResponse.FeedType.ATOM, 7L))));

            MvcTestResult result = post(URI, "{\"url\": \"https://example.com\"}");

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().isStrictlyEqualTo("""
                    {"finalUrl": "https://www.example.com/", "feeds": [
                      {"url": "https://www.example.com/rss", "title": "전체 기사", "type": "RSS",
                       "registeredSourceId": null},
                      {"url": "https://www.example.com/atom", "title": null, "type": "ATOM",
                       "registeredSourceId": 7}]}
                    """);
            verify(feedDiscoveryService).discover(new FeedDiscoveryRequest("https://example.com"));
        }

        @Test
        void noCandidatesIsOkWithEmptyList() {
            given(feedDiscoveryService.discover(any())).willReturn(new FeedDiscoveryResponse(null, List.of()));

            MvcTestResult result = post(URI, "{\"url\": \"https://example.com\"}");

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().isStrictlyEqualTo("{\"finalUrl\": null, \"feeds\": []}");
        }

        @Test
        void urlIsValidatedLikeRegistration() {
            assertInvalidFields(post(URI, "{}"), "url");
            assertInvalidFields(post(URI, "{\"url\": \"ftp://example.com/\"}"), "url");
            assertInvalidFields(post(URI, "{\"url\": \"example.com\"}"), "url");
            verifyNoInteractions(feedDiscoveryService);
        }

        @Test
        void neitherFeedNorHtmlIsUnprocessable() {
            given(feedDiscoveryService.discover(any())).willThrow(
                    new AdapterException("피드도 HTML 페이지도 아님 (Content-Type: image/png)"));

            MvcTestResult result = post(URI, "{\"url\": \"https://example.com/logo.png\"}");

            assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT);
            assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("image/png");
        }

        @Test
        void robotsDisallowedIsUnprocessable() {
            given(feedDiscoveryService.discover(any())).willThrow(
                    new RobotsDisallowedException("robots.txt가 허용하지 않음"));

            assertProblem(post(URI, "{\"url\": \"https://example.com\"}"), HttpStatus.UNPROCESSABLE_CONTENT);
        }

        @Test
        void blockedAddressIsUnprocessable() {
            BlockedAddressException blocked = new BlockedAddressException("내부 주소라 요청하지 않음: example.com");
            given(feedDiscoveryService.discover(any())).willThrow(new FetchException("https://example.com",
                    blocked.getMessage(), new ResourceAccessException("I/O error", blocked)));

            assertProblem(post(URI, "{\"url\": \"https://example.com\"}"), HttpStatus.UNPROCESSABLE_CONTENT);
        }

        @Test
        void fetchFailureIsBadGateway() {
            given(feedDiscoveryService.discover(any())).willThrow(
                    new FetchException("https://example.com", "HTTP 404"));

            assertProblem(post(URI, "{\"url\": \"https://example.com\"}"), HttpStatus.BAD_GATEWAY);
        }
    }

    @Nested
    class Opml {

        private static final String IMPORT_URI = "/api/sources/opml-import";

        private static final byte[] FILE = "<opml><body><outline text=\"한글\" xmlUrl=\"https://a.example.com/rss\"/></body></opml>"
                .getBytes(StandardCharsets.UTF_8);

        private MvcTestResult importFile(String contentType, byte[] content) {
            return mvc.post().uri(IMPORT_URI).contentType(contentType).content(content).exchange();
        }

        @Test
        void importReturns200WithCandidatesAndPassesFileBytesAsIs() throws Exception {
            given(opmlService.readCandidates(any())).willAnswer(invocation -> {
                // 본문을 문자열로 바꾸지 않고 바이트 그대로 넘긴다 (인코딩은 서버가 XML 선언으로 판단)
                assertThat(invocation.getArgument(0, InputStream.class).readAllBytes()).isEqualTo(FILE);
                return new OpmlImportResponse(
                        List.of(new OpmlImportResponse.Feed("https://a.example.com/rss", "한글", List.of("경제"), null),
                                new OpmlImportResponse.Feed("https://b.example.com/rss", null, List.of(), 3L)),
                        List.of(new OpmlImportResponse.Skipped("FTP", "ftp://c.example.com/", "http/https 주소가 아님")));
            });

            MvcTestResult result = importFile("text/x-opml", FILE);

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().isStrictlyEqualTo("""
                    {"feeds": [
                      {"url": "https://a.example.com/rss", "name": "한글", "labels": ["경제"], "registeredSourceId": null},
                      {"url": "https://b.example.com/rss", "name": null, "labels": [], "registeredSourceId": 3}],
                     "skipped": [{"title": "FTP", "xmlUrl": "ftp://c.example.com/", "reason": "http/https 주소가 아님"}]}
                    """);
        }

        @Test
        void importAcceptsAnyContentType() throws Exception {
            given(opmlService.readCandidates(any())).willReturn(new OpmlImportResponse(List.of(), List.of()));

            for (String type : List.of("application/xml", "text/xml", "application/octet-stream")) {
                assertThat(importFile(type, FILE)).hasStatus(HttpStatus.OK);
            }
        }

        @Test
        void tooLargeFileIs413() throws Exception {
            given(opmlService.readCandidates(any())).willThrow(new OpmlTooLargeException(OpmlService.MAX_BYTES));

            MvcTestResult result = importFile("text/x-opml", FILE);

            assertProblem(result, HttpStatus.CONTENT_TOO_LARGE);
            assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("OPML 파일이 너무 큽니다 (최대 1MB)");
        }

        @Test
        void notOpmlIs422() throws Exception {
            given(opmlService.readCandidates(any())).willThrow(new InvalidOpmlException("OPML 파일이 아닙니다"));

            assertProblem(importFile("text/x-opml", FILE), HttpStatus.UNPROCESSABLE_CONTENT);
        }

        @Test
        void exportIsAttachmentInOpmlType() {
            byte[] content = "<opml version=\"2.0\"/>".getBytes(StandardCharsets.UTF_8);
            given(opmlService.export()).willReturn(new OpmlService.OpmlFile("news-aggregator-20261210.opml", content));

            MvcTestResult result = mvc.get().uri("/api/sources/opml").exchange();

            // "opml"이 /{id}로 가지 않는다 (글자 그대로인 경로가 먼저)
            assertThat(result).hasStatus(HttpStatus.OK)
                    .hasContentType("text/x-opml;charset=UTF-8")
                    .hasHeader("Content-Disposition", "attachment; filename=\"news-aggregator-20261210.opml\"");
            assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(content);
            verifyNoInteractions(sourceService);
        }
    }
}
