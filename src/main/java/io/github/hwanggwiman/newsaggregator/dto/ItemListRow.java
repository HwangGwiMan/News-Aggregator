package io.github.hwanggwiman.newsaggregator.dto;

import java.time.Instant;

/**
 * 기사 목록 조회 쿼리의 결과 한 줄. JPQL `select new`로 바로 만든다.
 *
 * <p>엔티티 대신 필요한 값만 담은 record로 받으면, 소스 이름까지 join 한 번으로 가져오고
 * 지연 로딩(트랜잭션 밖에서 실패하거나 기사마다 쿼리가 더 나가는 N+1)을 신경 쓰지 않아도 된다.
 * `select new`는 중첩 객체를 만들 수 없어서 평평한 모양이고, API 응답 모양으로는 서비스가 바꾼다.
 *
 * @param bookmarkedAt 즐겨찾기한 시각. 즐겨찾기가 아니면 null (item_bookmark를 left join)
 */
public record ItemListRow(
        Long id,
        String title,
        String url,
        String summary,
        String author,
        Instant publishedAt,
        Instant createdAt,
        Instant displayAt,
        Long sourceId,
        String sourceName,
        Instant bookmarkedAt) {
}
