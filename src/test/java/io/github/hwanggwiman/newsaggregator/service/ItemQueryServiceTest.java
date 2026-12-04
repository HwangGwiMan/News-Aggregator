package io.github.hwanggwiman.newsaggregator.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.ItemCursor;
import io.github.hwanggwiman.newsaggregator.dto.ItemPageResponse;
import io.github.hwanggwiman.newsaggregator.dto.ItemResponse;
import io.github.hwanggwiman.newsaggregator.dto.SearchTerms;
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

/** 실제 PostgreSQL에서 정렬·keyset 페이지 나누기·소스 필터·검색을 확인한다. */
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

        ItemPageResponse page = service.list(null, null, null, 20);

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

        assertThat(service.list(null, null, null, 20).items())
                .extracting(ItemResponse::id).containsExactly(third, second, first);
    }

    @Test
    void returnsSourceIdAndName() {
        insert(blog, "블로그 글", T0, T0);

        ItemResponse item = service.list(null, null, null, 20).items().getFirst();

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
        assertThat(seen).isEqualTo(service.list(null, null, null, 100).items().stream().map(ItemResponse::id).toList());
    }

    @Test
    void newItemsArrivingBetweenPagesDoNotShiftLaterPages() {
        List<Long> existing = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            existing.add(insert(news, "기사" + i, T0.plusSeconds(i * 60L), T0.plusSeconds(i * 60L)));
        }
        ItemPageResponse first = service.list(null, null, null, 2);

        // 첫 페이지를 본 뒤 최신 기사가 들어온다. offset 방식이면 다음 페이지에 앞 페이지 기사가 또 나온다.
        insert(news, "새 기사", T0.plusSeconds(3600), T0.plusSeconds(3600));
        insert(news, "새 기사 2", T0.plusSeconds(3601), T0.plusSeconds(3601));

        List<Long> seen = new ArrayList<>(first.items().stream().map(ItemResponse::id).toList());
        String cursor = first.nextCursor();
        while (cursor != null) {
            ItemPageResponse page = service.list(null, null, ItemCursor.decode(cursor), 2);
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

        ItemPageResponse page = service.list(Long.MAX_VALUE, null, null, 20);

        assertThat(page.items()).isEmpty();
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void lastPageThatIsExactlyFullHasNoNextCursor() {
        insert(news, "a", T0, T0);
        insert(news, "b", T0.plusSeconds(1), T0);

        ItemPageResponse page = service.list(null, null, null, 2);

        // 하나 더 읽어 봐서 없으면 끝이다. 빈 다음 페이지를 한 번 더 요청하게 만들지 않는다.
        assertThat(page.items()).hasSize(2);
        assertThat(page.nextCursor()).isNull();
    }

    // ---- 검색 ----

    /** 검색 결과의 제목들 (한 페이지에 다 들어오게). */
    private List<String> searchTitles(String query) {
        return service.list(null, SearchTerms.parse(query), null, 100).items().stream().map(ItemResponse::title).toList();
    }

    @Test
    void findsKoreanWordInsideLongerWords() {
        // 형태소 분석 없이 부분 일치: 조사가 붙거나(경제가) 다른 말과 붙어 있어도(한국경제) 찾는다.
        insert(news, "경제가 살아난다", null);
        insert(news, "한국경제 전망", null);
        insert(news, "오늘의 날씨", null);

        assertThat(searchTitles("경제")).containsExactlyInAnyOrder("경제가 살아난다", "한국경제 전망");
    }

    @Test
    void ignoresCaseOfLatinLetters() {
        insert(news, "OpenAI releases a new MODEL", null);

        assertThat(searchTitles("openai Model")).containsExactly("OpenAI releases a new MODEL");
    }

    @Test
    void matchesTitleOrSummary() {
        insert(news, "제목에 반도체", null);
        insert(news, "다른 제목", "요약에 반도체");
        insert(news, "관계없는 기사", "관계없는 요약");

        assertThat(searchTitles("반도체")).containsExactlyInAnyOrder("제목에 반도체", "다른 제목");
    }

    @Test
    void everyWordMustAppearInTitleOrSummary() {
        insert(news, "경제 성장률 발표", null);
        insert(news, "경제 단신", "성장 둔화");          // 한 단어는 제목, 다른 단어는 요약에 있어도 된다
        insert(news, "경제 뉴스", "물가 상승");          // "성장"이 없다
        insert(news, "성장 산업", null);                // "경제"가 없다

        assertThat(searchTitles("경제 성장")).containsExactlyInAnyOrder("경제 성장률 발표", "경제 단신");
    }

    @Test
    void wildcardCharactersAreMatchedLiterally() {
        insert(news, "수익률 100% 달성", null);
        insert(news, "수익률 1000배", null);           // 이스케이프하지 않으면 %가 아무 글자로 걸린다
        insert(news, "snake_case 이름", null);
        insert(news, "snakeXcase 이름", null);         // 이스케이프하지 않으면 _가 아무 한 글자로 걸린다
        insert(news, "경로 C:\\temp", null);
        insert(news, "경로 C:temp", null);

        assertThat(searchTitles("100%")).containsExactly("수익률 100% 달성");
        assertThat(searchTitles("snake_case")).containsExactly("snake_case 이름");
        assertThat(searchTitles("C:\\temp")).containsExactly("경로 C:\\temp");
    }

    @Test
    void searchWorksWithSourceFilterAndPaging() {
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            expected.add(insert(news, "반도체 소식 " + i, null));
            insert(news, "다른 소식 " + i, null);
        }
        insert(blog, "블로그 반도체 글", null);

        assertThat(readAll(news.getId(), SearchTerms.parse("반도체"), 2)).containsExactlyElementsOf(expected.reversed());
    }

    private List<Long> readAll(Long sourceId, int size) {
        return readAll(sourceId, null, size);
    }

    private List<Long> readAll(Long sourceId, SearchTerms search, int size) {
        List<Long> seen = new ArrayList<>();
        ItemCursor cursor = null;
        do {
            ItemPageResponse page = service.list(sourceId, search, cursor, size);
            assertThat(page.items()).hasSizeLessThanOrEqualTo(size);
            page.items().forEach(item -> seen.add(item.id()));
            cursor = page.nextCursor() == null ? null : ItemCursor.decode(page.nextCursor());
        } while (cursor != null);
        return seen;
    }

    /** 수집기와 같은 경로(insertIfAbsent)로 저장한다. 수집 시각(created_at)을 직접 정할 수 있다. */
    private long insert(Source source, String title, Instant publishedAt, Instant collectedAt) {
        return insert(source, title, null, publishedAt, collectedAt);
    }

    /** 검색 테스트용: 넣는 순서대로 1초씩 늦은 발행 시각. */
    private long insert(Source source, String title, String summary) {
        return insert(source, title, summary, T0.plusSeconds(seq + 1L), T0);
    }

    private long insert(Source source, String title, String summary, Instant publishedAt, Instant collectedAt) {
        int n = ++seq;
        String url = "https://example.com/" + n;
        String dedupKey = "%064d".formatted(n);
        itemRepository.insertIfAbsent(source.getId(), title, url, url, dedupKey, summary, null, publishedAt, collectedAt);
        return itemRepository.findByDedupKey(dedupKey).orElseThrow().getId();
    }
}
