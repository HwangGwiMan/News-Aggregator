package io.github.hwanggwiman.newsaggregator.repository;

import io.github.hwanggwiman.newsaggregator.domain.Item;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemRepository extends JpaRepository<Item, Long>, ItemListQuery {

    Optional<Item> findByDedupKey(String dedupKey);

    /**
     * dedup_key가 이미 있으면 아무것도 하지 않고, 없으면 저장한다.
     *
     * <p>"있는지 확인 → 없으면 저장"을 두 번에 나눠 하면, 두 수집기가 동시에 확인했을 때 둘 다 저장을 시도한다.
     * ON CONFLICT는 판정과 저장을 DB가 한 문장 안에서 처리하므로 동시에 실행돼도 안전하다.
     * 중복이어도 기존 행은 바꾸지 않는다(먼저 수집한 기사가 남는다).
     *
     * <p>네이티브 쿼리는 JPA Auditing을 거치지 않으므로 created_at/updated_at을 직접 넣는다.
     *
     * @return 저장했으면 1, 중복이라 건너뛰었으면 0
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into item (source_id, title, url, canonical_url, dedup_key,
                              summary, author, published_at, created_at, updated_at)
            values (:sourceId, :title, :url, :canonicalUrl, :dedupKey,
                    :summary, :author, :publishedAt, :now, :now)
            on conflict (dedup_key) do nothing
            """)
    int insertIfAbsent(
            @Param("sourceId") Long sourceId,
            @Param("title") String title,
            @Param("url") String url,
            @Param("canonicalUrl") String canonicalUrl,
            @Param("dedupKey") String dedupKey,
            @Param("summary") String summary,
            @Param("author") String author,
            @Param("publishedAt") Instant publishedAt,
            @Param("now") Instant now);
}
