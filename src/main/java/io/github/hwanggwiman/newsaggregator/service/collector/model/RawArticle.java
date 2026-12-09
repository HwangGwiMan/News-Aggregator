package io.github.hwanggwiman.newsaggregator.service.collector.model;

import java.time.Instant;
import java.util.List;

/**
 * Adapter의 출력: 소스 형식에서 꺼낸 그대로의, 정리 전 기사.
 * 모든 필드가 null이거나 HTML이 섞여 있을 수 있다. 검증과 정리는 Normalizer가 맡는다.
 *
 * @param pageUrls 기사를 꺼낸 목록 페이지 자신의 주소들(HTML: 본문을 받은 주소, 문서의 base 주소). 링크가 이 중 하나와
 *                 같으면 기사가 아니다(빈 href, "#" 링크가 페이지 자신으로 풀린 것). 비교할 것이 없으면 빈 목록(RSS)
 */
public record RawArticle(
        String title,
        String url,
        String summary,
        String author,
        Instant publishedAt,
        List<String> pageUrls) {

    public RawArticle {
        pageUrls = pageUrls == null ? List.of() : List.copyOf(pageUrls);
    }

    /** 목록 페이지와 비교하지 않는 기사 (RSS: 항목마다 링크가 따로 있다). */
    public RawArticle(String title, String url, String summary, String author, Instant publishedAt) {
        this(title, url, summary, author, publishedAt, List.of());
    }
}
