package io.github.hwanggwiman.newsaggregator.repository;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.dto.LabelResponse;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SourceRepository extends JpaRepository<Source, Long> {

    /**
     * 수집할 때가 된 켜진 소스를 오래 기다린 순서로 가져오면서 행 잠금을 건다.
     *
     * <p>FOR UPDATE SKIP LOCKED: 다른 트랜잭션이 이미 잠근 행은 기다리지 않고 건너뛴다.
     * 수집기가 여러 개(서버 여러 대)여도 같은 소스를 동시에 가져가지 않는다.
     * 잠금은 트랜잭션이 끝나면 풀리므로, 호출하는 쪽은 같은 트랜잭션 안에서 next_fetch_at을 미뤄 둬야 한다.
     */
    @Query(nativeQuery = true, value = """
            select * from source
            where enabled and next_fetch_at <= :now
            order by next_fetch_at
            limit :limit
            for update skip locked
            """)
    List<Source> findDueForUpdate(@Param("now") Instant now, @Param("limit") int limit);

    /**
     * 수정하려고 읽을 때 쓴다. SELECT ... FOR UPDATE로 행을 잠가, 같은 소스를 고치는 다른 트랜잭션
     * (API 수정, Dispatcher 결과 기록)은 이 트랜잭션이 끝날 때까지 기다렸다가 바뀐 값을 읽는다.
     *
     * <p>잠그지 않으면: 둘이 같은 옛 값을 읽고 각자 고친 뒤, Hibernate는 모든 컬럼을 UPDATE하므로
     * 나중에 커밋한 쪽이 먼저 커밋한 쪽의 변경을 옛 값으로 덮어쓴다(lost update).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Source s where s.id = :id")
    Optional<Source> findByIdForUpdate(@Param("id") Long id);

    /**
     * 소스 목록. 라벨(@ElementCollection, 지연 로딩)을 함께 읽는다: 따로 두면 응답을 만들며 소스마다 라벨 쿼리가
     * 한 번씩 더 나간다(N+1). 라벨은 소스당 최대 10개라 join으로 늘어나는 행이 많지 않다.
     */
    @EntityGraph(attributePaths = "labels")
    List<Source> findAllByOrderByIdAsc();

    /** 라벨별 소스 수 (꺼진 소스 포함). 순서는 부르는 쪽이 정한다 (DB 정렬 규칙에 맡기지 않음). */
    @Query("select new io.github.hwanggwiman.newsaggregator.dto.LabelResponse(l, count(s)) "
            + "from Source s join s.labels l group by l")
    List<LabelResponse> countSourcesByLabel();

    /** 이 라벨이 붙은 소스의 id (꺼진 소스 포함: 이미 모은 기사는 소스를 꺼도 목록에 남으므로). */
    @Query("select s.id from Source s join s.labels l where l = :label")
    List<Long> findIdsByLabel(@Param("label") String label);

    /** 이 URL들로 등록된 소스의 (id, url). 피드 찾기가 후보마다 "이미 등록됨"을 한 번의 쿼리로 알아낸다. */
    @Query("select new io.github.hwanggwiman.newsaggregator.repository.SourceIdAndUrl(s.id, s.url) "
            + "from Source s where s.url in :urls")
    List<SourceIdAndUrl> findIdAndUrlByUrlIn(@Param("urls") Collection<String> urls);

    boolean existsByUrl(String url);

    boolean existsByUrlAndIdNot(String url, Long id);
}
