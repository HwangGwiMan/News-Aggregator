package io.github.hwanggwiman.newsaggregator.controller;

import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.service.ItemQueryService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/items")
public class ItemController {

    private final ItemQueryService itemQueryService;

    public ItemController(ItemQueryService itemQueryService) {
        this.itemQueryService = itemQueryService;
    }

    /**
     * 기사 목록 (표시 시각 최신순).
     *
     * <p>잘못된 요청 값은 여기서 400으로 바꾼다. HTTP를 아는 곳은 컨트롤러뿐이라서,
     * 서비스는 HTTP와 무관하게 두고 검사된 값만 받는다.
     * 오류 본문은 ProblemDetail(RFC 9457) 형식으로 나간다 (controller.ApiExceptionHandler).
     */
    @GetMapping
    public ItemPageResponse list(
            @RequestParam(required = false) Long sourceId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "" + ItemQueryService.DEFAULT_PAGE_SIZE) int size) {
        if (size < 1 || size > ItemQueryService.MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "size는 1~" + ItemQueryService.MAX_PAGE_SIZE + "이어야 합니다.");
        }
        return itemQueryService.list(sourceId, parseCursor(cursor), size);
    }

    private static ItemCursor parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            return ItemCursor.decode(cursor);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cursor가 올바르지 않습니다.", e);
        }
    }
}
