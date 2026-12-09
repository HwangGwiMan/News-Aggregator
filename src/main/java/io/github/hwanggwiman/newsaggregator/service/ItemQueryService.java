package io.github.hwanggwiman.newsaggregator.service;

import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemListRow;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.dto.ItemResponse;
import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 기사 목록 조회와 검색. 검색도 "조건이 하나 더 붙은 목록"이라 정렬·페이지 나누기·응답 형식이 같다. */
@Service
public class ItemQueryService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private final ItemRepository itemRepository;
    private final SourceRepository sourceRepository;

    public ItemQueryService(ItemRepository itemRepository, SourceRepository sourceRepository) {
        this.itemRepository = itemRepository;
        this.sourceRepository = sourceRepository;
    }

    /**
     * readOnly: 조회만 하므로 Hibernate가 변경 감지(flush)를 하지 않고, DB에도 읽기 전용 트랜잭션임을 알린다.
     *
     * @param sourceId 이 소스의 기사만. null이면 전체. 없는 소스면 빈 목록
     * @param label    이 라벨이 붙은 소스의 기사만(정리된 값). null이면 전체. 없는 라벨이면 빈 목록
     * @param bookmarkedOnly true면 즐겨찾기한 기사만
     * @param search   이 단어들이 모두 제목이나 요약에 들어 있는 기사만. null이면 검색하지 않음
     * @param after    앞 페이지가 준 커서. null이면 첫 페이지
     * @param size     1~{@value #MAX_PAGE_SIZE}. 요청 값 검사는 dto.ItemListRequest가 하고, 여기서는 잘못된 호출만 막는다
     */
    @Transactional(readOnly = true)
    public ItemPageResponse list(
            Long sourceId, String label, boolean bookmarkedOnly, SearchTerms search, ItemCursor after, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size는 1~" + MAX_PAGE_SIZE + "이어야 함: " + size);
        }

        // 하나 더 읽어서 다음 페이지가 있는지 판단한다. 전체 개수를 세는 쿼리가 따로 필요 없다.
        List<Long> labelSources = null;
        if (label != null) {
            // 라벨을 소스 id 목록으로 먼저 바꾸고 기사는 source_id in (...)으로 찾는다 (쿼리 두 번).
            // 기사 쿼리 안에서 exists (source_label ...)로 거르면 플래너가 "라벨 하나 = 소스 하나 = 기사의 1/소스 수"로
            // 어림해 최신순 인덱스를 따라 읽는데, 그 소스의 기사가 적거나 오래됐으면 기사 전체를 읽는다
            // (20만 건에서 약 80ms). id를 알면 소스별 통계로 고르므로 기사가 적은 소스는 소스 인덱스를 쓴다(0.1ms).
            labelSources = sourceRepository.findIdsByLabel(label);
            if (labelSources.isEmpty()) {
                return new ItemPageResponse(List.of(), null);
            }
        }
        List<ItemListRow> rows = itemRepository.findPage(sourceId, labelSources, bookmarkedOnly, search, after, size + 1);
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
