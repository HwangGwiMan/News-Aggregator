package io.github.hwanggwiman.newsaggregator.service.collector.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Item;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class, DefaultArticleStore.class,
        DefaultArticleStoreTest.FixedClockConfig.class})
class DefaultArticleStoreTest {

    static final Instant NOW = Instant.parse("2026-12-03T09:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    ArticleStore store;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    SourceRepository sourceRepository;

    Source rss;
    Source api;

    @BeforeEach
    void setUp() {
        rss = sourceRepository.save(new Source("RSS 소스", SourceType.RSS, "https://example.com/rss", NOW));
        api = sourceRepository.save(new Source("API 소스", SourceType.API, "https://example.com/api", NOW));
    }

    static NormalizedArticle article(String key, String title) {
        String dedupKey = key.repeat(64);
        return new NormalizedArticle(
                title, "https://example.com/" + key, "https://example.com/" + key, dedupKey,
                null, null, null);
    }

    @Test
    void savesNewArticlesWithAllFields() {
        Instant publishedAt = Instant.parse("2026-12-03T08:30:00Z");
        NormalizedArticle full = new NormalizedArticle(
                "제목", "http://www.example.com/a?utm_source=rss", "https://example.com/a", "a".repeat(64),
                "요약", "기자", publishedAt);

        SaveResult result = store.saveAll(rss, List.of(full, article("b", "둘째")));

        assertThat(result).isEqualTo(new SaveResult(2, 0));
        Item saved = itemRepository.findByDedupKey("a".repeat(64)).orElseThrow();
        assertThat(saved.getTitle()).isEqualTo("제목");
        assertThat(saved.getUrl()).isEqualTo("http://www.example.com/a?utm_source=rss");
        assertThat(saved.getCanonicalUrl()).isEqualTo("https://example.com/a");
        assertThat(saved.getSummary()).isEqualTo("요약");
        assertThat(saved.getAuthor()).isEqualTo("기자");
        assertThat(saved.getPublishedAt()).isEqualTo(publishedAt);
        assertThat(saved.getSource().getId()).isEqualTo(rss.getId());
        assertThat(saved.getCreatedAt()).isEqualTo(NOW);
        assertThat(saved.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void savesArticleWithNullOptionalFields() {
        SaveResult result = store.saveAll(rss, List.of(article("a", "제목")));

        assertThat(result.inserted()).isEqualTo(1);
        Item saved = itemRepository.findByDedupKey("a".repeat(64)).orElseThrow();
        assertThat(saved.getSummary()).isNull();
        assertThat(saved.getAuthor()).isNull();
        assertThat(saved.getPublishedAt()).isNull();
    }

    @Test
    void skipsExistingArticleWithoutChangingIt() {
        store.saveAll(rss, List.of(article("a", "원래 제목")));

        SaveResult result = store.saveAll(rss, List.of(article("a", "바뀐 제목"), article("b", "새 기사")));

        assertThat(result).isEqualTo(new SaveResult(1, 1));
        assertThat(itemRepository.findByDedupKey("a".repeat(64)).orElseThrow().getTitle()).isEqualTo("원래 제목");
        assertThat(itemRepository.count()).isEqualTo(2);
    }

    @Test
    void sameArticleTwiceInOneBatchIsSavedOnce() {
        SaveResult result = store.saveAll(rss, List.of(article("a", "제목"), article("a", "제목")));

        assertThat(result).isEqualTo(new SaveResult(1, 1));
        assertThat(itemRepository.count()).isEqualTo(1);
    }

    @Test
    void sameArticleFromAnotherSourceKeepsFirstSource() {
        store.saveAll(rss, List.of(article("a", "제목")));

        SaveResult result = store.saveAll(api, List.of(article("a", "제목")));

        assertThat(result).isEqualTo(new SaveResult(0, 1));
        assertThat(itemRepository.findByDedupKey("a".repeat(64)).orElseThrow().getSource().getId())
                .isEqualTo(rss.getId());
    }

    @Test
    void emptyListSavesNothing() {
        assertThat(store.saveAll(rss, List.of())).isEqualTo(new SaveResult(0, 0));
    }

    @Test
    void unsavedSourceIsRejected() {
        Source unsaved = new Source("저장 안 된 소스", SourceType.RSS, "https://example.com/new", NOW);

        assertThatThrownBy(() -> store.saveAll(unsaved, List.of(article("a", "제목"))))
                .isInstanceOf(NullPointerException.class);
    }
}
