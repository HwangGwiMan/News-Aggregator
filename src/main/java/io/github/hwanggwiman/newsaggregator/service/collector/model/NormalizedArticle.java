package io.github.hwanggwiman.newsaggregator.service.collector.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Normalizer의 출력: 검증과 정리를 마쳐 그대로 Item으로 저장할 수 있는 기사.
 *
 * @param title        HTML 제거, 공백 정리를 마친 제목 (필수)
 * @param url          원본 URL (앞뒤 공백만 제거, 링크용)
 * @param canonicalUrl 정규화 URL (중복 판별용)
 * @param dedupKey     canonicalUrl의 SHA-256 (16진수 64자)
 * @param summary      정리된 요약, 없으면 null
 * @param author       정리된 작성자(최대 200자), 없으면 null
 * @param publishedAt  발행 시각, 없거나 믿을 수 없으면 null
 */
public record NormalizedArticle(
        String title,
        String url,
        String canonicalUrl,
        String dedupKey,
        String summary,
        String author,
        Instant publishedAt) {

    public NormalizedArticle {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(canonicalUrl, "canonicalUrl");
        Objects.requireNonNull(dedupKey, "dedupKey");
    }
}
