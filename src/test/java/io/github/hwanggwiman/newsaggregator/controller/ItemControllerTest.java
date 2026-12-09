package io.github.hwanggwiman.newsaggregator.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.github.hwanggwiman.newsaggregator.config.ClockConfig;
import io.github.hwanggwiman.newsaggregator.config.SecurityConfig;
import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.dto.ItemResponse;
import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
import io.github.hwanggwiman.newsaggregator.service.ItemBookmarkService;
import io.github.hwanggwiman.newsaggregator.service.ItemNotFoundException;
import io.github.hwanggwiman.newsaggregator.service.ItemQueryService;
import io.github.hwanggwiman.newsaggregator.support.LoggedInMockMvc;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** HTTP 계층만: 요청 값 해석, 응답 JSON 모양, 잘못된 요청의 400. 조회 로직은 ItemQueryServiceTest가 본다. */
@WebMvcTest(ItemController.class)
@Import({SecurityConfig.class, ClockConfig.class, LoggedInMockMvc.class})
class ItemControllerTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    ItemQueryService service;

    @MockitoBean
    ItemBookmarkService bookmarkService;

    private MvcTestResult getItems(String query) {
        return mvc.get().uri("/api/items" + query).exchange();
    }

    /** 검색어에는 공백이 들어가므로 param()으로 넘겨 인코딩을 맡긴다. */
    private MvcTestResult search(String q) {
        return mvc.get().uri("/api/items").param("q", q).exchange();
    }

    /** 400 ProblemDetail이고, errors에 정확히 이 필드들이 들어 있는지. 서비스는 불리지 않아야 한다. */
    private void assertInvalidFields(MvcTestResult result, String... fields) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(400);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactlyInAnyOrder((Object[]) fields);
        verify(service, never()).list(any(), any(), anyBoolean(), any(), any(), anyInt());
    }

    @Test
    void returnsPageAsJson() {
        Instant collected = Instant.parse("2026-12-04T01:05:00Z");
        ItemResponse item = new ItemResponse(
                7L, "제목", "https://example.com/a", "요약", null, null, collected, collected,
                new ItemResponse.SourceRef(3L, "뉴스"), true);
        given(service.list(null, null, false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .willReturn(new ItemPageResponse(List.of(item), "NEXT"));

        MvcTestResult result = getItems("");

        assertThat(result).hasStatusOk().hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(result).bodyJson().extractingPath("$.items[0].id").isEqualTo(7);
        assertThat(result).bodyJson().extractingPath("$.items[0].title").isEqualTo("제목");
        assertThat(result).bodyJson().extractingPath("$.items[0].url").isEqualTo("https://example.com/a");
        // 시각은 ISO-8601 문자열(UTC). 시간대 변환은 화면에서 한다.
        assertThat(result).bodyJson().extractingPath("$.items[0].collectedAt").isEqualTo("2026-12-04T01:05:00Z");
        assertThat(result).bodyJson().extractingPath("$.items[0].displayAt").isEqualTo("2026-12-04T01:05:00Z");
        assertThat(result).bodyJson().extractingPath("$.items[0].publishedAt").isNull();
        assertThat(result).bodyJson().extractingPath("$.items[0].source.id").isEqualTo(3);
        assertThat(result).bodyJson().extractingPath("$.items[0].source.name").isEqualTo("뉴스");
        assertThat(result).bodyJson().extractingPath("$.items[0].bookmarked").isEqualTo(true);
        assertThat(result).bodyJson().extractingPath("$.nextCursor").isEqualTo("NEXT");
    }

    @Test
    void passesSourceIdCursorAndSize() {
        ItemCursor cursor = new ItemCursor(Instant.parse("2026-12-04T01:00:00.5Z"), 42L);
        given(service.list(3L, null, false, null, cursor, 50)).willReturn(new ItemPageResponse(List.of(), null));

        MvcTestResult result = getItems("?sourceId=3&cursor=" + cursor.encode() + "&size=50");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.items").asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.nextCursor").isNull();
        verify(service).list(3L, null, false, null, cursor, 50);
    }

    @ParameterizedTest
    @ValueSource(strings = {"?cursor=", "?size=", "?cursor=&size=", "?q="})
    void emptyValuesMeanDefaults(String query) {
        given(service.list(null, null, false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .willReturn(new ItemPageResponse(List.of(), null));

        assertThat(getItems(query)).hasStatusOk();
        verify(service).list(null, null, false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE);
    }

    @Test
    void passesSearchTerms() {
        SearchTerms terms = new SearchTerms(List.of("경제", "성장"));
        given(service.list(null, null, false, terms, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .willReturn(new ItemPageResponse(List.of(), null));

        assertThat(search(" 경제  성장 ")).hasStatusOk();
        verify(service).list(null, null, false, terms, null, ItemQueryService.DEFAULT_PAGE_SIZE);
    }

    @Test
    void blankSearchQueryMeansNoSearch() {
        given(service.list(null, null, false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .willReturn(new ItemPageResponse(List.of(), null));

        assertThat(search("   ")).hasStatusOk();
        verify(service).list(null, null, false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE);
    }

    @Test
    void passesNormalizedLabel() {
        given(service.list(null, "국내 경제", false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .willReturn(new ItemPageResponse(List.of(), null));

        // 소스에 저장할 때와 같이 정리해서 찾는다 (앞뒤 공백, 안쪽 여러 공백)
        assertThat(mvc.get().uri("/api/items").param("label", " 국내\u3000 경제 ").exchange()).hasStatusOk();
        verify(service).list(null, "국내 경제", false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void blankLabelMeansNoFilter(String label) {
        given(service.list(null, null, false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .willReturn(new ItemPageResponse(List.of(), null));

        assertThat(mvc.get().uri("/api/items").param("label", label).exchange()).hasStatusOk();
        verify(service).list(null, null, false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE);
    }

    /** 저장될 수 없는 라벨은 찾을 것도 없지만, 빈 목록 대신 400으로 잘못 보낸 것을 알려 준다. */
    @ParameterizedTest
    @ValueSource(strings = {"경제\u0000", "\u0007"})
    void rejectsLabelWithControlCharacters(String label) {
        assertInvalidFields(mvc.get().uri("/api/items").param("label", label).exchange(), "label");
    }

    @Test
    void rejectsTooLongLabel() {
        MvcTestResult result = mvc.get().uri("/api/items").param("label", "가".repeat(31)).exchange();

        assertInvalidFields(result, "label");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").asString().contains("30자");
    }

    static List<String> overLimitQueries() {
        return List.of("가 나 다 라 마 바", "가".repeat(SearchTerms.MAX_LENGTH + 1));
    }

    @ParameterizedTest
    @MethodSource("overLimitQueries")
    void rejectsSearchQueryOverLimits(String q) {
        MvcTestResult result = search(q);

        assertInvalidFields(result, "q");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").asString().contains("검색어");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a\u0000b", "경제 \u0007"})
    void rejectsSearchQueryWithControlCharacters(String q) {
        // NUL이 ilike 인자로 DB까지 가면 500이 되던 경우. 한도 초과와 다른 메시지로 알려 준다
        MvcTestResult result = search(q);

        assertInvalidFields(result, "q");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").asString().contains("제어 문자");
    }

    @Test
    void tabsAndLineBreaksSeparateSearchWords() {
        SearchTerms terms = new SearchTerms(List.of("경제", "성장"));
        given(service.list(null, null, false, terms, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .willReturn(new ItemPageResponse(List.of(), null));

        assertThat(search("경제\t성장\n")).hasStatusOk();
        verify(service).list(null, null, false, terms, null, ItemQueryService.DEFAULT_PAGE_SIZE);
    }

    @Test
    void rejectsCursorWithControlCharacters() {
        // 커서는 Base64URL이라 해석에서 걸린다 (이미 400이던 것을 확인)
        assertInvalidFields(mvc.get().uri("/api/items").param("cursor", "abc\u0000").exchange(), "cursor");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "100"})
    void acceptsSizeAtBounds(String size) {
        given(service.list(any(), any(), anyBoolean(), any(), any(), anyInt())).willReturn(new ItemPageResponse(List.of(), null));

        assertThat(getItems("?size=" + size)).hasStatusOk();
        verify(service).list(null, null, false, null, null, Integer.parseInt(size));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "101"})
    void rejectsSizeOutOfRange(String size) {
        assertInvalidFields(getItems("?size=" + size), "size");
    }

    @Test
    void rejectsInvalidCursor() {
        MvcTestResult result = getItems("?cursor=not-a-cursor!");

        assertInvalidFields(result, "cursor");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").asString().contains("nextCursor");
    }

    /** 타입 변환 실패도 같은 errors 형식으로. 스프링 기본 메시지(내부 클래스 이름 포함)는 내보내지 않는다. */
    @ParameterizedTest
    @CsvSource({"size=abc, size", "sourceId=abc, sourceId", "size=1.5, size", "bookmarked=abc, bookmarked"})
    void rejectsNonNumericParameters(String query, String field) throws Exception {
        MvcTestResult result = getItems("?" + query);

        assertInvalidFields(result, field);
        assertThat(result).bodyJson().extractingPath("$.errors[0].message").isEqualTo("형식이 올바르지 않습니다");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("java.lang");
    }

    @Test
    void reportsAllValidationErrorsAtOnce() {
        assertInvalidFields(getItems("?size=0&cursor=broken"), "size", "cursor");
    }

    /**
     * record는 생성자로 값을 받으므로, 형식 오류(타입 변환 실패)가 하나라도 있으면 객체를 만들지 못해
     * 나머지 검증(@Min, 커서 형식)은 실행되지 않는다. 형식 오류를 먼저 알려 주고, 고치면 다음 오류가 보인다.
     */
    @Test
    void formatErrorsAreReportedBeforeValidationErrors() {
        assertInvalidFields(getItems("?size=0&cursor=broken&sourceId=x"), "sourceId");
    }

    // ---- 즐겨찾기 ----

    /** true만 조건이다. 스프링이 true로 읽는 다른 표기(yes, on, 1)도 받는다. */
    @ParameterizedTest
    @ValueSource(strings = {"true", "TRUE", "yes", "on", "1"})
    void bookmarkedTrueFiltersBookmarks(String value) {
        given(service.list(any(), any(), anyBoolean(), any(), any(), anyInt()))
                .willReturn(new ItemPageResponse(List.of(), null));

        assertThat(getItems("?bookmarked=" + value)).hasStatusOk();
        verify(service).list(null, null, true, null, null, ItemQueryService.DEFAULT_PAGE_SIZE);
    }

    /** false·빈 값은 "즐겨찾기 안 한 것만"이 아니라 조건 없음. */
    @ParameterizedTest
    @ValueSource(strings = {"?bookmarked=false", "?bookmarked=", "?bookmarked=0"})
    void bookmarkedFalseOrEmptyMeansNoFilter(String query) {
        given(service.list(any(), any(), anyBoolean(), any(), any(), anyInt()))
                .willReturn(new ItemPageResponse(List.of(), null));

        assertThat(getItems(query)).hasStatusOk();
        verify(service).list(null, null, false, null, null, ItemQueryService.DEFAULT_PAGE_SIZE);
    }

    @Test
    void putBookmarkIs204() {
        MvcTestResult result = mvc.put().uri("/api/items/7/bookmark").exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result).body().isEmpty();
        verify(bookmarkService).bookmark(7L);
    }

    @Test
    void deleteBookmarkIs204() {
        MvcTestResult result = mvc.delete().uri("/api/items/7/bookmark").exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        verify(bookmarkService).unbookmark(7L);
    }

    @Test
    void bookmarkOfUnknownItemIs404Problem() {
        willThrow(new ItemNotFoundException(9L)).given(bookmarkService).bookmark(9L);
        willThrow(new ItemNotFoundException(9L)).given(bookmarkService).unbookmark(9L);

        for (MvcTestResult result : List.of(
                mvc.put().uri("/api/items/9/bookmark").exchange(),
                mvc.delete().uri("/api/items/9/bookmark").exchange())) {
            assertThat(result).hasStatus(HttpStatus.NOT_FOUND)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
            assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("기사를 찾을 수 없음: id=9");
        }
    }

    @Test
    void nonNumericItemIdIs400() {
        MvcTestResult result = mvc.put().uri("/api/items/abc/bookmark").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        verify(bookmarkService, never()).bookmark(any());
    }
}
