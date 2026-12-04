package io.github.hwanggwiman.newsaggregator.service;

import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemListRow;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.dto.ItemResponse;
import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 기사 목록 조회와 검색. 검색도 "조건이 하나 더 붙은 목록"이라 정렬·페이지 나누기·응답 형식이 같다. */
@Service
public class ItemQueryService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private final ItemRepository itemRepository;

    public ItemQueryService(ItemRepository itemRepository) {
        this.itemRepository = itemRepository;
    }

    /**
     * readOnly: 조회만 하므로 Hibernate가 변경 감지(flush)를 하지 않고, DB에도 읽기 전용 트랜잭션임을 알린다.
     *
     * @param sourceId 이 소스의 기사만. null이면 전체. 없는 소스면 빈 목록
     * @param search   이 단어들이 모두 제목이나 요약에 들어 있는 기사만. null이면 검색하지 않음
     * @param after    앞 페이지가 준 커서. null이면 첫 페이지
     * @param size     1~{@value #MAX_PAGE_SIZE}. 요청 값 검사는 dto.ItemListRequest가 하고, 여기서는 잘못된 호출만 막는다
     */
    @Transactional(readOnly = true)
    public ItemPageResponse list(Long sourceId, SearchTerms search, ItemCursor after, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size는 1~" + MAX_PAGE_SIZE + "이어야 함: " + size);
        }

        // 하나 더 읽어서 다음 페이지가 있는지 판단한다. 전체 개수를 세는 쿼리가 따로 필요 없다.
        List<ItemListRow> rows = itemRepository.findPage(sourceId, search, after, size + 1);
        boolean hasNext = rows.size() > size;
        List<ItemListRow> page = hasNext ? rows.subList(0, size) : rows;

        String nextCursor = null;
        if (hasNext) {
            ItemListRow last = page.getLast();
            nextCursor = new ItemCursor(last.displayAt(), last.id()).encode();
        }
        return new ItemPageResponse(page.stream().map(ItemResponse::from).toList(), nextCursor);
    }
}
