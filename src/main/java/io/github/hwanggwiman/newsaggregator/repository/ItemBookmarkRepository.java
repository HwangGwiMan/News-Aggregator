package io.github.hwanggwiman.newsaggregator.repository;

import io.github.hwanggwiman.newsaggregator.domain.ItemBookmark;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemBookmarkRepository extends JpaRepository<ItemBookmark, Long> {

    /**
     * 기사가 있고 아직 즐겨찾기가 아니면 즐겨찾기로 저장한다.
     *
     * <p>{@code select ... from item where id = ?}로 넣으므로 "기사가 있는지"와 저장이 한 문장이다. 없는 기사면
     * 넣을 행이 없어 0이 되고, 외래 키 오류(처리되지 않은 예외, 500)가 나지 않는다.
     * {@code on conflict do nothing}이라 같은 요청이 동시에 와도 하나만 저장되고 나머지는 0이다
     * (기사 저장의 ItemRepository.insertIfAbsent와 같은 이유). 기사의 표시 시각도 같은 문장에서 복사한다.
     *
     * <p>네이티브 쿼리는 JPA Auditing을 거치지 않으므로 created_at을 직접 넣는다.
     *
     * @return 저장했으면 1, 이미 즐겨찾기이거나 없는 기사면 0
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into item_bookmark (item_id, display_at, created_at)
            select id, display_at, :now from item where id = :itemId
            on conflict (item_id) do nothing
            """)
    int insertIfAbsent(@Param("itemId") Long itemId, @Param("now") Instant now);

    /**
     * 즐겨찾기를 지운다. 엔티티를 읽어 오지 않고 바로 지운다(deleteById는 먼저 select한다).
     *
     * @return 지웠으면 1, 즐겨찾기가 아니었으면 0
     */
    @Modifying
    @Query("delete from ItemBookmark b where b.itemId = :itemId")
    int deleteByItemId(@Param("itemId") Long itemId);
}
