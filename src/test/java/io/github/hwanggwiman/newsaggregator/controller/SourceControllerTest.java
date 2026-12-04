package io.github.hwanggwiman.newsaggregator.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.service.source.DuplicateSourceUrlException;
import io.github.hwanggwiman.newsaggregator.service.source.SourceNotFoundException;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import io.github.hwanggwiman.newsaggregator.service.source.UnsupportedSourceTypeException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * HTTP 계약(상태 코드, 헤더, JSON 형식, 검증, 오류 형식)만 확인한다.
 * 웹 계층 빈만 띄우고(DB 없음) 서비스는 가짜로 바꿔 끼워서 빠르다. 규칙 자체는 SourceServiceIntegrationTest에서 확인한다.
 */
@WebMvcTest(SourceController.class)
class SourceControllerTest {

    private static final Instant T0 = Instant.parse("2026-12-04T00:00:00Z");
    private static final SourceResponse RESPONSE = new SourceResponse(
            1L, "내 피드", SourceType.RSS, "https://example.com/rss", true, 30,
            T0, null, 0, null, T0, T0);

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    SourceService sourceService;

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
        verify(sourceService).create(new SourceCreateRequest("내 피드", SourceType.RSS, "https://example.com/rss", null));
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
        given(sourceService.create(any())).willThrow(new UnsupportedSourceTypeException(SourceType.HTML));

        MvcTestResult result = post("/api/sources",
                """
                {"name": "내 피드", "type": "HTML", "url": "https://example.com/"}
                """);

        assertProblem(result, HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("HTML");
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
        verify(sourceService).update(1L, new SourceUpdateRequest(null, null, null, false));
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
}
