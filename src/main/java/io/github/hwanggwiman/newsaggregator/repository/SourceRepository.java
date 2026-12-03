package io.github.hwanggwiman.newsaggregator.repository;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
