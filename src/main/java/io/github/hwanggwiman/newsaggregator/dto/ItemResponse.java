package io.github.hwanggwiman.newsaggregator.dto;

import java.time.Instant;

/**
 * 기사 목록의 기사 하나.
 *
 * @param publishedAt 피드의 발행 시각. 없을 수 있다
 * @param collectedAt 수집 시각
 * @param displayAt   정렬 기준이자 화면에 보여 줄 시각 (발행 시각, 없으면 수집 시각)
 * @param bookmarked  즐겨찾기했는지. 라벨(소스에 붙음)과 달리 기사마다 다른 값이라 기사에 싣는다
 */
public record ItemResponse(
        Long id,
        String title,
        String url,
        String summary,
        String author,
        Instant publishedAt,
        Instant collectedAt,
        Instant displayAt,
        SourceRef source,
        boolean bookmarked) {

    public record SourceRef(Long id, String name) {
    }

    public static ItemResponse from(ItemListRow row) {
        return new ItemResponse(
                row.id(),
                row.title(),
                row.url(),
                row.summary(),
                row.author(),
                row.publishedAt(),
                row.createdAt(),
                row.displayAt(),
                new SourceRef(row.sourceId(), row.sourceName()),
                row.bookmarkedAt() != null);
    }
}
