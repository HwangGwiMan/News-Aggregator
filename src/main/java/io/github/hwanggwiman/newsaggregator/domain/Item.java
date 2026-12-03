package io.github.hwanggwiman.newsaggregator.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/** 수집한 기사. 생성 시각(createdAt)이 곧 수집 시각이다. */
@Entity
@Table(name = "item")
public class Item extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 기본값(즉시 로딩)이면 기사 목록 조회 때 소스 조회 쿼리가 추가로 나가므로(N+1) 지연 로딩으로 둔다. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false)
    private Source source;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String url;

    @Column(name = "canonical_url", nullable = false)
    private String canonicalUrl;

    @Column(name = "dedup_key", nullable = false, unique = true, length = 64)
    private String dedupKey;

    private String summary;

    @Column(length = 200)
    private String author;

    @Column(name = "published_at")
    private Instant publishedAt;

    /** JPA 전용. */
    protected Item() {
    }

    public Item(
            Source source,
            String title,
            String url,
            String canonicalUrl,
            String dedupKey,
            String summary,
            String author,
            Instant publishedAt) {
        this.source = Objects.requireNonNull(source, "source");
        this.title = Objects.requireNonNull(title, "title");
        this.url = Objects.requireNonNull(url, "url");
        this.canonicalUrl = Objects.requireNonNull(canonicalUrl, "canonicalUrl");
        this.dedupKey = Objects.requireNonNull(dedupKey, "dedupKey");
        this.summary = summary;
        this.author = author;
        this.publishedAt = publishedAt;
    }

    public Long getId() {
        return id;
    }

    public Source getSource() {
        return source;
    }

    public String getTitle() {
        return title;
    }

    public String getUrl() {
        return url;
    }

    public String getCanonicalUrl() {
        return canonicalUrl;
    }

    public String getDedupKey() {
        return dedupKey;
    }

    public String getSummary() {
        return summary;
    }

    public String getAuthor() {
        return author;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }
}
