package io.github.hwanggwiman.newsaggregator.service.source;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.LabelResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 실제 PostgreSQL에서 소스 라벨 규칙(등록, 전체 교체, 수집 상태와의 관계, 라벨 목록)을 확인한다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SourceLabelIntegrationTest {

    @Autowired
    SourceService sourceService;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    PlatformTransactionManager transactionManager;

    @AfterEach
    void cleanUp() {
        sourceRepository.deleteAllInBatch();
    }

    private SourceResponse create(String url, List<String> labels) {
        return sourceService.create(new SourceCreateRequest("소스", SourceType.RSS, url, null, null, labels));
    }

    private SourceResponse changeLabels(Long id, List<String> labels) {
        return sourceService.update(id, new SourceUpdateRequest(null, null, null, null, null, labels));
    }

    @Test
    void createStoresNormalizedLabelsSorted() {
        SourceResponse created = create("https://example.com/rss", List.of(" 경제 ", "IT", "경제", "공공　기관"));

        assertThat(created.labels()).containsExactly("IT", "경제", "공공 기관");
        assertThat(sourceService.find(created.id()).labels()).containsExactly("IT", "경제", "공공 기관");
    }

    @Test
    void labelsDefaultToEmpty() {
        assertThat(create("https://example.com/rss", null).labels()).isEmpty();
    }

    @Test
    void updateReplacesWholeSetNullKeepsEmptyClears() {
        Long id = create("https://example.com/rss", List.of("경제", "IT")).id();

        assertThat(changeLabels(id, List.of("IT", "공공")).labels()).containsExactly("IT", "공공");
        assertThat(sourceService.update(id, new SourceUpdateRequest("새 이름", null, null, null, null, null)).labels())
                .containsExactly("IT", "공공");
        assertThat(changeLabels(id, List.of()).labels()).isEmpty();
        assertThat(sourceService.find(id).labels()).isEmpty();
    }

    @Test
    void changingLabelsDoesNotTouchCollectState() {
        // 라벨은 수집 설정이 아니다: URL·선택자와 달리 조건부 요청 값·실패 기록·다음 수집 시각을 그대로 둔다.
        Long id = create("https://example.com/rss", List.of("경제")).id();
        // DB(timestamptz)는 마이크로초까지라 맞춰 둔다.
        Instant later = Instant.now().plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Source source = sourceRepository.findById(id).orElseThrow();
            source.recordFailure(Instant.now(), "HTTP 500");
            source.updateCacheValidators("\"v1\"", null);
            source.fetchNow(later);
        });

        SourceResponse updated = changeLabels(id, List.of("IT"));

        assertThat(updated.consecutiveFailures()).isEqualTo(1);
        assertThat(updated.lastError()).isEqualTo("HTTP 500");
        assertThat(updated.nextFetchAt()).isEqualTo(later);
        assertThat(sourceRepository.findById(id).orElseThrow().getEtag()).isEqualTo("\"v1\"");
    }

    @Test
    void changingOnlyLabelsUpdatesUpdatedAt() {
        // 컬렉션만 바뀌면 source 행은 그대로라 JPA Auditing이 수정 시각을 갱신하지 않을 수 있다.
        SourceResponse created = create("https://example.com/rss", List.of("경제"));

        SourceResponse updated = changeLabels(created.id(), List.of("IT"));

        assertThat(updated.updatedAt()).isAfter(created.updatedAt());
        assertThat(sourceService.find(created.id()).updatedAt()).isEqualTo(updated.updatedAt());
    }

    @Test
    void sameLabelsDoNotUpdateUpdatedAt() {
        SourceResponse created = create("https://example.com/rss", List.of("경제", "IT"));

        SourceResponse updated = changeLabels(created.id(), List.of(" IT", "경제"));

        assertThat(updated.updatedAt()).isEqualTo(created.updatedAt());
    }

    @Test
    void labelListCountsSourcesIncludingDisabledSortedByName() {
        create("https://a.example.com/rss", List.of("경제", "IT"));
        Long disabled = create("https://b.example.com/rss", List.of("IT", "공공")).id();
        sourceService.update(disabled, new SourceUpdateRequest(null, null, null, false, null, null));
        create("https://c.example.com/rss", List.of());

        assertThat(sourceService.findLabels()).containsExactly(
                new LabelResponse("IT", 2), new LabelResponse("경제", 1), new LabelResponse("공공", 1));
    }
}
