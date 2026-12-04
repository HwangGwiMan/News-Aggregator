package io.github.hwanggwiman.newsaggregator.dto;

import java.util.List;

/**
 * 기사 목록 한 페이지.
 *
 * @param nextCursor 다음 페이지를 요청할 때 cursor로 보낼 값. 마지막 페이지면 null
 */
public record ItemPageResponse(List<ItemResponse> items, String nextCursor) {

    public ItemPageResponse {
        items = List.copyOf(items);
    }
}
