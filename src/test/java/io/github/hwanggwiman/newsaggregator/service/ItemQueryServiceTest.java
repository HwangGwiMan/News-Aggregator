package io.github.hwanggwiman.newsaggregator.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.dto.ItemResponse;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

/** 실제 PostgreSQL에서 정렬·keyset 페이지 나누기·소스 필터를 확인한다. */
@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class, ItemQueryService.class})
class ItemQueryServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-04T00:00:00Z");

    @Autowired
    ItemQueryService service;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    SourceRepository sourceRepository;

    Source news;
    Source blog;
    int seq;

    @BeforeEach
    void setUp() {
        news = sourceRepository.save(new Source("뉴스", SourceType.RSS, "https://news.example.com/rss"));
        blog = sourceRepository.save(new Source("블로그", SourceType.RSS, "https://blog.example.com/rss"));
    }

    @Test
    void ordersByPublishedAtAndFallsBackToCollectedAt() {
        // 발행 시각이 있으면 수집 시각과 관계없이 발행 시각 자리에 온다.
        long oldButCollectedLate = insert(news, "오래된 기사", T0.minusSeconds(3600), T0.plusSeconds(600));
        long noPublishedAt = insert(news, "발행 시각 없음", null, T0.plusSeconds(60));
        long latest = insert(news, "최신 기사", T0.plusSeconds(120), T0.plusSeconds(180));

        ItemPageResponse page = service.list(null, null, 20);

        assertThat(page.items()).extracting(ItemResponse::id).containsExactly(latest, noPublishedAt, oldButCollectedLate);
        ItemResponse fallback = page.items().get(1);
        assertThat(fallback.publishedAt()).isNull();
        assertThat(fallback.displayAt()).isEqualTo(fallback.collectedAt()).isEqualTo(T0.plusSeconds(60));
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void breaksTiesByIdDescending() {
        // 한 번 수집분은 수집 시각이 같아서, 발행 시각이 없으면 표시 시각이 모두 같다.
        long first = insert(news, "a", null, T0);
        long second = insert(news, "b", null, T0);
        long third = insert(news, "c", null, T0);

        assertThat(service.list(null, null, 20).items())
                .extracting(ItemResponse::id).containsExactly(third, second, first);
    }

    @Test
    void returnsSourceIdAndName() {
        insert(blog, "블로그 글", T0, T0);

        ItemResponse item = service.list(null, null, 20).items().getFirst();

        assertThat(item.source()).isEqualTo(new ItemResponse.SourceRef(blog.getId(), "블로그"));
        assertThat(item.title()).isEqualTo("블로그 글");
    }

    @Test
    void pagesThroughEverythingExactlyOnceEvenWithTies() {
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            // 같은 시각 둘씩 + 발행 시각 없는 것 섞기: 페이지 경계가 동률 한가운데에 걸리게 한다.
            Instant at = T0.plusSeconds(i / 2 * 60L);
            expected.add(insert(news, "기사" + i, i % 3 == 0 ? null : at, at));
        }

        List<Long> seen = readAll(null, 2);

        assertThat(seen).containsExactlyInAnyOrderElementsOf(expected).doesNotHaveDuplicates();
        assertThat(seen).isEqualTo(service.list(null, null, 100).items().stream().map(ItemResponse::id).toList());
    }

    @Test
    void newItemsArrivingBetweenPagesDoNotShiftLaterPages() {
        List<Long> existing = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            existing.add(insert(news, "기사" + i, T0.plusSeconds(i * 60L), T0.plusSeconds(i * 60L)));
        }
        ItemPageResponse first = service.list(null, null, 2);

        // 첫 페이지를 본 뒤 최신 기사가 들어온다. offset 방식이면 다음 페이지에 앞 페이지 기사가 또 나온다.
        insert(news, "새 기사", T0.plusSeconds(3600), T0.plusSeconds(3600));
        insert(news, "새 기사 2", T0.plusSeconds(3601), T0.plusSeconds(3601));

        List<Long> seen = new ArrayList<>(first.items().stream().map(ItemResponse::id).toList());
        String cursor = first.nextCursor();
        while (cursor != null) {
            ItemPageResponse page = service.list(null, ItemCursor.decode(cursor), 2);
            page.items().forEach(item -> seen.add(item.id()));
            cursor = page.nextCursor();
        }

        assertThat(seen).containsExactlyElementsOf(existing.reversed());
    }

    @Test
    void filtersBySourceAcrossPages() {
        List<Long> newsIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            newsIds.add(insert(news, "뉴스" + i, T0.plusSeconds(i * 60L), T0));
            insert(blog, "블로그" + i, T0.plusSeconds(i * 60L + 30), T0);
        }

        assertThat(readAll(news.getId(), 2)).containsExactlyElementsOf(newsIds.reversed());
    }

    @Test
    void unknownSourceGivesEmptyPage() {
        insert(news, "기사", T0, T0);

        ItemPageResponse page = service.list(Long.MAX_VALUE, null, 20);

        assertThat(page.items()).isEmpty();
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void lastPageThatIsExactlyFullHasNoNextCursor() {
        insert(news, "a", T0, T0);
        insert(news, "b", T0.plusSeconds(1), T0);

        ItemPageResponse page = service.list(null, null, 2);

        // 하나 더 읽어 봐서 없으면 끝이다. 빈 다음 페이지를 한 번 더 요청하게 만들지 않는다.
        assertThat(page.items()).hasSize(2);
        assertThat(page.nextCursor()).isNull();
    }

    private List<Long> readAll(Long sourceId, int size) {
        List<Long> seen = new ArrayList<>();
        ItemCursor cursor = null;
        do {
            ItemPageResponse page = service.list(sourceId, cursor, size);
            assertThat(page.items()).hasSizeLessThanOrEqualTo(size);
            page.items().forEach(item -> seen.add(item.id()));
            cursor = page.nextCursor() == null ? null : ItemCursor.decode(page.nextCursor());
        } while (cursor != null);
        return seen;
    }

    /** 수집기와 같은 경로(insertIfAbsent)로 저장한다. 수집 시각(created_at)을 직접 정할 수 있다. */
    private long insert(Source source, String title, Instant publishedAt, Instant collectedAt) {
        int n = ++seq;
        String url = "https://example.com/" + n;
        String dedupKey = "%064d".formatted(n);
        itemRepository.insertIfAbsent(source.getId(), title, url, url, dedupKey, null, null, publishedAt, collectedAt);
        return itemRepository.findByDedupKey(dedupKey).orElseThrow().getId();
    }
}
