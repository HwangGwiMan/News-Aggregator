package io.github.hwanggwiman.newsaggregator.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.ItemBookmark;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.repository.ItemBookmarkRepository;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/** 실제 PostgreSQL에서 즐겨찾기 추가·해제가 멱등인지, 없는 기사를 알아보는지 확인한다. */
@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class, ItemBookmarkService.class,
        ItemBookmarkServiceTest.FixedClockConfig.class})
class ItemBookmarkServiceTest {

    static final Instant NOW = Instant.parse("2026-12-09T03:00:00.123456Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    ItemBookmarkService service;

    @Autowired
    ItemBookmarkRepository bookmarkRepository;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    EntityManager em;

    long itemId;

    @BeforeEach
    void setUp() {
        Source source = sourceRepository.save(new Source("뉴스", SourceType.RSS, "https://news.example.com/rss", NOW));
        String dedupKey = "b".repeat(64);
        itemRepository.insertIfAbsent(source.getId(), "기사", "https://news.example.com/1", "https://news.example.com/1",
                dedupKey, null, null, null, NOW.minusSeconds(3600));
        itemId = itemRepository.findByDedupKey(dedupKey).orElseThrow().getId();
    }

    @Test
    void bookmarkStoresClockTimeAndCopiesDisplayAt() {
        service.bookmark(itemId);

        ItemBookmark bookmark = bookmarkRepository.findById(itemId).orElseThrow();
        assertThat(bookmark.getCreatedAt()).isEqualTo(NOW);
        // "즐겨찾기만" 목록의 정렬·커서가 기사 목록과 같으려면 기사의 표시 시각과 같아야 한다
        assertThat(bookmark.getDisplayAt())
                .isEqualTo(itemRepository.findById(itemId).orElseThrow().getDisplayAt())
                .isEqualTo(NOW.minusSeconds(3600));
    }

    @Test
    void bookmarkingTwiceKeepsOneRowAndFirstTime() {
        service.bookmark(itemId);
        service.bookmark(itemId);

        assertThat(bookmarkRepository.count()).isEqualTo(1);
        assertThat(bookmarkRepository.findById(itemId).orElseThrow().getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void unbookmarkRemovesRowAndRepeatingIsFine() {
        service.bookmark(itemId);

        service.unbookmark(itemId);
        service.unbookmark(itemId);

        assertThat(bookmarkRepository.existsById(itemId)).isFalse();
    }

    @Test
    void unbookmarkingItemThatWasNeverBookmarkedIsFine() {
        service.unbookmark(itemId);

        assertThat(bookmarkRepository.count()).isZero();
    }

    @Test
    void unknownItemIsNotFoundForBoth() {
        long unknown = itemId + 1000;

        // 외래 키 오류(500)가 아니라 "없는 기사"로 알려 준다
        assertThatThrownBy(() -> service.bookmark(unknown))
                .isInstanceOf(ItemNotFoundException.class).hasMessageContaining("id=" + unknown);
        assertThatThrownBy(() -> service.unbookmark(unknown))
                .isInstanceOf(ItemNotFoundException.class);
        assertThat(bookmarkRepository.count()).isZero();
    }

    @Test
    void deletingItemDeletesItsBookmark() {
        // 기사 삭제 API는 없지만, 나중에 지울 때 외래 키에 막히지 않는지 (V8 on delete cascade)
        service.bookmark(itemId);

        em.createNativeQuery("delete from item where id = :id").setParameter("id", itemId).executeUpdate();

        assertThat(bookmarkRepository.existsById(itemId)).isFalse();
    }
}
