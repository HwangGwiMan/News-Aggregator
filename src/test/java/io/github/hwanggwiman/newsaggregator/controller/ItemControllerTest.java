package io.github.hwanggwiman.newsaggregator.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.dto.ItemResponse;
import io.github.hwanggwiman.newsaggregator.service.ItemQueryService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** HTTP 계층만: 요청 값 해석, 응답 JSON 모양, 잘못된 요청의 400. 조회 로직은 ItemQueryServiceTest가 본다. */
@WebMvcTest(ItemController.class)
class ItemControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ItemQueryService service;

    @Test
    void returnsPageAsJson() throws Exception {
        Instant collected = Instant.parse("2026-12-04T01:05:00Z");
        ItemResponse item = new ItemResponse(
                7L, "제목", "https://example.com/a", "요약", null, null, collected, collected,
                new ItemResponse.SourceRef(3L, "뉴스"));
        when(service.list(null, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .thenReturn(new ItemPageResponse(List.of(item), "NEXT"));

        mvc.perform(get("/api/items"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items[0].id").value(7))
                .andExpect(jsonPath("$.items[0].title").value("제목"))
                .andExpect(jsonPath("$.items[0].url").value("https://example.com/a"))
                // 시각은 ISO-8601 문자열(UTC). 시간대 변환은 화면에서 한다.
                .andExpect(jsonPath("$.items[0].collectedAt").value("2026-12-04T01:05:00Z"))
                .andExpect(jsonPath("$.items[0].displayAt").value("2026-12-04T01:05:00Z"))
                .andExpect(jsonPath("$.items[0].publishedAt").isEmpty())
                .andExpect(jsonPath("$.items[0].source.id").value(3))
                .andExpect(jsonPath("$.items[0].source.name").value("뉴스"))
                .andExpect(jsonPath("$.nextCursor").value("NEXT"));
    }

    @Test
    void passesSourceIdCursorAndSize() throws Exception {
        ItemCursor cursor = new ItemCursor(Instant.parse("2026-12-04T01:00:00.5Z"), 42L);
        when(service.list(3L, cursor, 50)).thenReturn(new ItemPageResponse(List.of(), null));

        mvc.perform(get("/api/items")
                        .param("sourceId", "3")
                        .param("cursor", cursor.encode())
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").isEmpty());

        verify(service).list(3L, cursor, 50);
    }

    @Test
    void blankCursorMeansFirstPage() throws Exception {
        when(service.list(null, null, ItemQueryService.DEFAULT_PAGE_SIZE))
                .thenReturn(new ItemPageResponse(List.of(), null));

        mvc.perform(get("/api/items").param("cursor", "")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "101"})
    void rejectsSizeOutOfRange(String size) throws Exception {
        mvc.perform(get("/api/items").param("size", size))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value(containsString("size")));

        verify(service, never()).list(any(), any(), anyInt());
    }

    @Test
    void rejectsInvalidCursor() throws Exception {
        mvc.perform(get("/api/items").param("cursor", "not-a-cursor!"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString("cursor")));

        verify(service, never()).list(any(), any(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=abc", "sourceId=abc"})
    void rejectsNonNumericParameters(String query) throws Exception {
        mvc.perform(get("/api/items?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }
}
