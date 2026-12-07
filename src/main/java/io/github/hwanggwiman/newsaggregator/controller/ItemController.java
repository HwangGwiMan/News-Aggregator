package io.github.hwanggwiman.newsaggregator.controller;

import io.github.hwanggwiman.newsaggregator.dto.ItemListRequest;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.service.ItemQueryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
     * <p>요청 값 검사는 ItemListRequest의 Bean Validation이 맡는다. 잘못되면 ApiExceptionHandler가
     * 400 ProblemDetail(`errors`에 필드별 메시지)로 바꾼다. 서비스는 HTTP와 무관하게 검사된 값만 받는다.
     */
    @GetMapping
    public ItemPageResponse list(@Valid @ModelAttribute ItemListRequest request) {
        return itemQueryService.list(request.sourceId(), request.labelFilter(), request.search(), request.after(), request.pageSize());
    }
}
