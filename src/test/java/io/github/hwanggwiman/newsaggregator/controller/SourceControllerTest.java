package io.github.hwanggwiman.newsaggregator.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewRequest;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewResponse;
import io.github.hwanggwiman.newsaggregator.dto.HtmlSelectorsDto;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.service.collector.HtmlPreviewService;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.AdapterException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.BlockedAddressException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsDisallowedException;
import io.github.hwanggwiman.newsaggregator.service.source.DuplicateSourceUrlException;
import io.github.hwanggwiman.newsaggregator.service.source.HtmlSelectorsNotAllowedException;
import io.github.hwanggwiman.newsaggregator.service.source.SourceNotFoundException;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import io.github.hwanggwiman.newsaggregator.service.source.UnsupportedSourceTypeException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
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
class SourceControllerTest {

    private static final Instant T0 = Instant.parse("2026-12-04T00:00:00Z");
    private static final SourceResponse RESPONSE = new SourceResponse(
            1L, "내 피드", SourceType.RSS, "https://example.com/rss", null, true, 30,
            T0, null, 0, null, T0, T0);

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    SourceService sourceService;

    @MockitoBean
    HtmlPreviewService htmlPreviewService;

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
        verify(sourceService).create(new SourceCreateRequest("내 피드", SourceType.RSS, "https://example.com/rss", null, null));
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
        verify(sourceService).create(new SourceCreateRequest("내 피드", SourceType.RSS, "https://한글.kr/rss", null, null));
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
                2L, "예제 뉴스", SourceType.HTML, "https://example.com/news", selectors, true, 30,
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
                new SourceCreateRequest("예제 뉴스", SourceType.HTML, "https://example.com/news", null, selectors));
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
        verify(sourceService).update(1L, new SourceUpdateRequest(null, null, null, false, null));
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
}
