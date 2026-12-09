package io.github.hwanggwiman.newsaggregator.repository;

import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemListRow;
import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * keyset 페이지 나누기: offset 대신 "앞 페이지 마지막 기사보다 뒤"라는 조건으로 다음 페이지를 찾는다.
 * 맨 위에 새 기사가 들어와도 중복·누락이 없고, 페이지가 깊어져도 인덱스에서 시작 위치를 바로 찾는다.
 *
 * <p>조건이 있을 때만 where 절을 붙인다. {@code (:sourceId is null or i.source.id = :sourceId)}처럼 한 쿼리로
 * 합치면, PostgreSQL이 준비된 문장의 범용 실행 계획을 쓸 때 조건을 인덱스에 걸지 못해 느려질 수 있다.
 * 붙이는 조각은 고정된 문자열이고 값은 모두 바인딩 파라미터라서 SQL 주입 걱정은 없다.
 */
class ItemListQueryImpl implements ItemListQuery {

    private final EntityManager em;

    ItemListQueryImpl(EntityManager em) {
        this.em = em;
    }

    @Override
    public List<ItemListRow> findPage(
            Long sourceId, Collection<Long> sourceIn, boolean bookmarkedOnly, SearchTerms search, ItemCursor after,
            int limit) {
        if (sourceIn != null && sourceIn.isEmpty()) {
            // 빈 in ()은 SQL 문법 오류이고, 어차피 결과가 없다
            return List.of();
        }
        List<String> conditions = new ArrayList<>();
        List<String> patterns = search == null ? List.of() : search.likePatterns();
        if (sourceId != null) {
            // SQL에는 join한 source 쪽(s.id = ?)으로 나가지만, PostgreSQL이 join 조건으로 item.source_id = ?를 이끌어내
            // (source_id, display_at, id) 인덱스를 쓴다. (실행 계획으로 확인)
            conditions.add("i.source.id = :sourceId");
        }
        if (sourceIn != null) {
            // 라벨 필터. 라벨 대신 소스 id 목록으로 받는 이유는 ItemQueryService.list 참고
            conditions.add("i.source.id in :sourceIn");
        }
        for (int n = 0; n < patterns.size(); n++) {
            // 단어마다 (제목 or 요약), 단어끼리는 and. ilike는 PostgreSQL ILIKE로 나가고 pg_trgm GIN 인덱스를 쓴다(V5).
            // lower(..) like lower(..)로 쓰면 식이 달라져 인덱스를 못 쓴다.
            // escape를 명시해 SearchTerms가 이스케이프한 %, _를 글자로 다루게 한다.
            conditions.add("(i.title ilike :q%1$d escape '%2$s' or i.summary ilike :q%1$d escape '%2$s')"
                    .formatted(n, SearchTerms.LIKE_ESCAPE));
        }
        // 즐겨찾기는 기사마다 하나뿐이라(item_bookmark의 기본 키가 item_id) join해도 행이 늘지 않는다.
        // 전체 목록은 left join: 최신순 인덱스로 고른 기사마다 기본 키로 찾아 즐겨찾기 여부만 붙인다.
        // 즐겨찾기만 볼 때는 inner join이고, 정렬과 keyset을 즐겨찾기 표에 복사해 둔 표시 시각(b.displayAt = i.displayAt)으로
        // 한다. 같은 값이라 순서와 커서는 똑같고, 플래너가 즐겨찾기 표의 (display_at, item_id) 인덱스로 21개만 읽는다.
        // item 쪽 값으로 정렬하면 즐겨찾기가 많고 오래된 기사일 때 최신순 인덱스로 기사 거의 전체를 읽는다(V8 주석).
        // ItemBookmark는 Item과 연관관계가 없어 "on"으로 잇는다(엔티티 join).
        String bookmarkJoin = bookmarkedOnly ? "join" : "left join";
        String orderAt = bookmarkedOnly ? "b.displayAt" : "i.displayAt";
        String orderId = bookmarkedOnly ? "b.itemId" : "i.id";
        if (after != null) {
            // 행 비교: (display_at < ?) or (display_at = ? and id < ?)와 같은 뜻이고,
            // PostgreSQL은 이 형태를 (display_at desc, id desc) 인덱스의 범위 조건으로 바로 쓴다.
            conditions.add("(%s, %s) < (:afterDisplayAt, :afterId)".formatted(orderAt, orderId));
        }

        String jpql = """
                select new io.github.hwanggwiman.newsaggregator.dto.ItemListRow(
                    i.id, i.title, i.url, i.summary, i.author,
                    i.publishedAt, i.createdAt, i.displayAt, s.id, s.name, b.createdAt)
                from Item i join i.source s
                %s ItemBookmark b on b.itemId = i.id
                """.formatted(bookmarkJoin)
                + (conditions.isEmpty() ? "" : "where " + String.join(" and ", conditions) + "\n")
                + "order by %s desc, %s desc".formatted(orderAt, orderId);

        TypedQuery<ItemListRow> query = em.createQuery(jpql, ItemListRow.class).setMaxResults(limit);
        if (sourceId != null) {
            query.setParameter("sourceId", sourceId);
        }
        if (sourceIn != null) {
            query.setParameter("sourceIn", sourceIn);
        }
        for (int n = 0; n < patterns.size(); n++) {
            query.setParameter("q" + n, patterns.get(n));
        }
        if (after != null) {
            query.setParameter("afterDisplayAt", after.displayAt());
            query.setParameter("afterId", after.id());
        }
        return query.getResultList();
    }
}
