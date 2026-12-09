package io.github.hwanggwiman.newsaggregator.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Item;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class ItemRepositoryTest {

    private static final String DEDUP_KEY = "a".repeat(64);

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    TestEntityManager em;

    Source rss;
    Source api;

    @BeforeEach
    void setUp() {
        rss = sourceRepository.save(new Source("RSS 소스", SourceType.RSS, "https://example.com/rss", Instant.now()));
        api = sourceRepository.save(new Source("API 소스", SourceType.API, "https://example.com/api", Instant.now()));
    }

    @Test
    void savesAndReloadsItemWithSource() {
        Instant publishedAt = Instant.parse("2026-12-01T09:30:00Z");
        Item saved = itemRepository.save(new Item(
                rss, "제목", "https://example.com/news/1?utm_source=rss", "https://example.com/news/1",
                DEDUP_KEY, "요약", "기자", publishedAt));
        em.flush();
        em.clear();

        Item found = itemRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getTitle()).isEqualTo("제목");
        assertThat(found.getUrl()).isEqualTo("https://example.com/news/1?utm_source=rss");
        assertThat(found.getCanonicalUrl()).isEqualTo("https://example.com/news/1");
        assertThat(found.getDedupKey()).isEqualTo(DEDUP_KEY);
        assertThat(found.getSummary()).isEqualTo("요약");
        assertThat(found.getAuthor()).isEqualTo("기자");
        assertThat(found.getPublishedAt()).isEqualTo(publishedAt);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getSource().getId()).isEqualTo(rss.getId());
    }

    @Test
    void optionalFieldsCanBeNull() {
        Item saved = itemRepository.saveAndFlush(new Item(
                rss, "제목", "https://example.com/news/1", "https://example.com/news/1",
                DEDUP_KEY, null, null, null));

        assertThat(saved.getId()).isNotNull();
    }

    @Test
    void displayAtIsPublishedAtWhenPresent() {
        Instant publishedAt = Instant.parse("2026-12-01T09:30:00Z");
        Item saved = itemRepository.saveAndFlush(new Item(
                rss, "제목", "https://example.com/news/1", "https://example.com/news/1",
                DEDUP_KEY, null, null, publishedAt));

        // @Generated: 저장 직후 DB가 계산한 값을 다시 읽어 온다.
        assertThat(saved.getDisplayAt()).isEqualTo(publishedAt);
    }

    @Test
    void displayAtFallsBackToCollectedAtWhenPublishedAtIsMissing() {
        Instant collectedAt = Instant.parse("2026-12-02T00:00:00Z");
        itemRepository.insertIfAbsent(rss.getId(), "제목", "https://example.com/news/1",
                "https://example.com/news/1", DEDUP_KEY, null, null, null, collectedAt);

        Item found = itemRepository.findByDedupKey(DEDUP_KEY).orElseThrow();

        assertThat(found.getPublishedAt()).isNull();
        assertThat(found.getDisplayAt()).isEqualTo(found.getCreatedAt()).isEqualTo(collectedAt);
    }

    @Test
    void rejectsDuplicateDedupKeyEvenFromDifferentSource() {
        itemRepository.saveAndFlush(new Item(
                rss, "제목", "https://example.com/news/1", "https://example.com/news/1",
                DEDUP_KEY, null, null, null));

        // 중복 판별은 전역: 다른 소스가 같은 기사를 가져와도 막힌다.
        assertThatThrownBy(() -> itemRepository.saveAndFlush(new Item(
                api, "같은 기사", "https://example.com/news/1", "https://example.com/news/1",
                DEDUP_KEY, null, null, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
