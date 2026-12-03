package io.github.hwanggwiman.newsaggregator.service.collector.model;

import java.time.Instant;

/**
 * Adapter의 출력: 소스 형식에서 꺼낸 그대로의, 정리 전 기사.
 * 모든 필드가 null이거나 HTML이 섞여 있을 수 있다. 검증과 정리는 Normalizer가 맡는다.
 */
public record RawArticle(
        String title,
        String url,
        String summary,
        String author,
        Instant publishedAt) {
}
