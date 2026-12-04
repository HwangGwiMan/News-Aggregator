package io.github.hwanggwiman.newsaggregator.repository;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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

    List<Source> findAllByOrderByIdAsc();

    boolean existsByUrl(String url);

    boolean existsByUrlAndIdNot(String url, Long id);
}
