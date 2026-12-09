package io.github.hwanggwiman.newsaggregator.service.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.Item;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DedupKeyGenerator;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 처음부터 끝까지: 테스트 서버의 가짜 RSS → HTTP 수집 → 파싱 → 정리 → PostgreSQL 저장.
 * 실제 스프링 빈 구성(RestClient 설정, Adapter 등록 등)을 그대로 쓴다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SourceCollectorIntegrationTest {

    @Autowired
    SourceCollector collector;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    DedupKeyGenerator dedupKeyGenerator;

    private final TestHttpServer server = new TestHttpServer()
            .respondWithResource("/feed.xml", "application/rss+xml; charset=UTF-8", "/feeds/collector-feed.xml");

    @AfterEach
    void tearDown() {
        server.close();
        itemRepository.deleteAllInBatch();
        sourceRepository.deleteAllInBatch();
    }

    @Test
    void collectsRssFeedIntoDatabase() {
        Source source = sourceRepository.save(new Source("통합 테스트 RSS", SourceType.RSS, server.url("/feed.xml"), Instant.now()));

        CollectResult result = collector.collect(source);

        // 5건 중 제목 없음 1, 잘못된 링크 1은 건너뜀. 1번 기사의 다른 표기 1건은 중복.
        assertThat(result).isEqualTo(CollectResult.modified(5, 2, 2, 1, CacheValidators.NONE));
        List<Item> items = itemRepository.findAll();
        assertThat(items).extracting(Item::getCanonicalUrl).containsExactlyInAnyOrder(
                "https://it.example.com/articles/1", "https://it.example.com/articles/2");

        Item first = itemRepository.findByDedupKey(
                dedupKeyGenerator.generate("https://it.example.com/articles/1")).orElseThrow();
        assertThat(first.getTitle()).isEqualTo("정상 기사 1");
        assertThat(first.getSummary()).isEqualTo("요약 1");
        assertThat(first.getPublishedAt()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
    }

    @Test
    void collectingAgainSavesNothingNew() {
        Source source = sourceRepository.save(new Source("통합 테스트 RSS", SourceType.RSS, server.url("/feed.xml"), Instant.now()));
        collector.collect(source);

        CollectResult second = collector.collect(source);

        assertThat(second).isEqualTo(CollectResult.modified(5, 2, 0, 3, CacheValidators.NONE));
        assertThat(itemRepository.count()).isEqualTo(2);
    }
}
