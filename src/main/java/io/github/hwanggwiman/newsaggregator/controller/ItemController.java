package io.github.hwanggwiman.newsaggregator.controller;

import io.github.hwanggwiman.newsaggregator.dto.ItemListRequest;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.service.ItemBookmarkService;
import io.github.hwanggwiman.newsaggregator.service.ItemQueryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/items")
public class ItemController {

    private final ItemQueryService itemQueryService;
    private final ItemBookmarkService itemBookmarkService;

    public ItemController(ItemQueryService itemQueryService, ItemBookmarkService itemBookmarkService) {
        this.itemQueryService = itemQueryService;
        this.itemBookmarkService = itemBookmarkService;
    }

    /**
     * 기사 목록 (표시 시각 최신순).
     *
     * <p>요청 값 검사는 ItemListRequest의 Bean Validation이 맡는다. 잘못되면 ApiExceptionHandler가
     * 400 ProblemDetail(`errors`에 필드별 메시지)로 바꾼다. 서비스는 HTTP와 무관하게 검사된 값만 받는다.
     */
    @GetMapping
    public ItemPageResponse list(@Valid @ModelAttribute ItemListRequest request) {
        return itemQueryService.list(
                request.sourceId(), request.labelFilter(), request.bookmarkedOnly(),
                request.search(), request.after(), request.pageSize());
    }

    /**
     * 즐겨찾기 추가. "즐겨찾기 상태로 만든다"는 뜻이라 PUT이다: 이미 즐겨찾기여도 204(멱등).
     * POST(만들기)로 두면 두 번째 요청을 409로 할지 정해야 하고, 화면이 두 번 누른 것을 오류로 다뤄야 한다.
     */
    @PutMapping("/{id}/bookmark")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void bookmark(@PathVariable Long id) {
        itemBookmarkService.bookmark(id);
    }

    /** 즐겨찾기 해제. 즐겨찾기가 아니어도 204(멱등). 없는 기사는 둘 다 404. */
    @DeleteMapping("/{id}/bookmark")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unbookmark(@PathVariable Long id) {
        itemBookmarkService.unbookmark(id);
    }
}
