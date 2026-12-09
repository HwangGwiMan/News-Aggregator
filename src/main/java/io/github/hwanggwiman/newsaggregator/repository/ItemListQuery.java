package io.github.hwanggwiman.newsaggregator.repository;

import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemListRow;
import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
import java.util.Collection;
import java.util.List;

/**
 * 기사 목록 조회. 조건 조합에 따라 쿼리를 만들어야 해서 메서드 이름 쿼리나 @Query 대신 직접 구현한다.
 * ({@link ItemRepository}가 이 인터페이스를 상속하고, Spring Data가 {@code ItemListQueryImpl}을 찾아 연결한다)
 */
public interface ItemListQuery {

    /**
     * 표시 시각 최신순(같으면 id 큰 순)으로 기사를 가져온다.
     *
     * @param sourceId 이 소스의 기사만. null이면 전체
     * @param sourceIn 이 소스들 중 하나의 기사만. null이면 제한 없음, 비었으면 결과 없음 (라벨 필터: 라벨의 소스들)
     * @param bookmarkedOnly true면 즐겨찾기한 기사만
     * @param search   단어마다 제목이나 요약에 들어 있는 기사만(단어끼리는 AND). null이면 검색하지 않음
     * @param after    이 위치보다 뒤의 기사만. null이면 처음부터
     * @param limit    최대 개수
     */
    List<ItemListRow> findPage(
            Long sourceId, Collection<Long> sourceIn, boolean bookmarkedOnly, SearchTerms search, ItemCursor after, int limit);
}
