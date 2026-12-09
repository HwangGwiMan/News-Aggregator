package io.github.hwanggwiman.newsaggregator.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.LabelResponse;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 라벨 저장(V7 source_label): DB 제약조건, 소스와 함께 지워짐, 목록 조회의 쿼리 수, 바뀐 라벨만 쓰는지.
 * 제약조건은 엔티티 검사를 거치지 않도록 SQL로 직접 넣어 본다.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class SourceLabelPersistenceTest {

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    EntityManager entityManager;

    @Autowired
    JdbcTemplate jdbcTemplate;

    Statistics statistics;

    @BeforeEach
    void setUp() {
        statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
    }

    private Source save(String name, String url, List<String> labels) {
        Source source = new Source(name, SourceType.RSS, url, Instant.now());
        source.changeLabels(labels, Instant.now());
        return sourceRepository.saveAndFlush(source);
    }

    private void insertLabel(Long sourceId, String label) {
        jdbcTemplate.update("insert into source_label (source_id, label) values (?, ?)", sourceId, label);
    }

    @Test
    void labelsRoundTrip() {
        Long id = save("뉴스", "https://example.com/rss", List.of("경제", "IT")).getId();
        entityManager.clear();

        assertThat(sourceRepository.findById(id).orElseThrow().getLabels()).containsExactly("IT", "경제");
        assertThat(jdbcTemplate.queryForList("select label from source_label where source_id = ? order by label",
                String.class, id)).containsExactlyInAnyOrder("경제", "IT");
    }

    @Test
    void emptyLabelIsRejectedByDatabase() {
        Long id = save("뉴스", "https://example.com/rss", List.of()).getId();

        assertThatThrownBy(() -> insertLabel(id, ""))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("source_label_label_check");
    }

    @Test
    void lengthLimitCountsCharactersNotBytes() {
        // 애플리케이션은 코드 포인트로 센다. DB의 varchar(30)도 같은 단위인지 확인한다 (UTF-8 바이트로 세면 안 됨).
        Long id = save("뉴스", "https://example.com/rss", List.of()).getId();
        insertLabel(id, "가".repeat(29) + "😀");

        assertThatThrownBy(() -> insertLabel(id, "가".repeat(31)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameLabelTwiceOnOneSourceIsRejectedByDatabase() {
        Long id = save("뉴스", "https://example.com/rss", List.of("경제")).getId();

        assertThatThrownBy(() -> insertLabel(id, "경제"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("source_label_pkey");
    }

    @Test
    void labelsGoAwayWithTheirSource() {
        Long id = save("뉴스", "https://example.com/rss", List.of("경제")).getId();

        jdbcTemplate.update("delete from source where id = ?", id);

        assertThat(jdbcTemplate.queryForObject("select count(*) from source_label", Long.class)).isZero();
    }

    @Test
    void countsSourcesPerLabel() {
        save("뉴스", "https://news.example.com/rss", List.of("경제", "IT"));
        save("블로그", "https://blog.example.com/rss", List.of("IT"));
        save("라벨 없음", "https://none.example.com/rss", List.of());

        assertThat(sourceRepository.countSourcesByLabel())
                .containsExactlyInAnyOrder(new LabelResponse("IT", 2), new LabelResponse("경제", 1));
    }

    @Test
    void listingSourcesReadsLabelsInOneQuery() {
        for (int i = 0; i < 3; i++) {
            save("소스" + i, "https://example.com/rss" + i, List.of("라벨" + i, "공통"));
        }
        entityManager.clear();
        statistics.clear();

        List<List<String>> labels = sourceRepository.findAllByOrderByIdAsc().stream().map(Source::getLabels).toList();

        // 지연 로딩이면 소스 수만큼 쿼리가 더 나간다(N+1).
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
        assertThat(labels).containsExactly(List.of("공통", "라벨0"), List.of("공통", "라벨1"), List.of("공통", "라벨2"));
    }

    @Test
    void replacingLabelsWritesOnlyChangedRows() {
        Long id = save("뉴스", "https://example.com/rss", List.of("경제", "IT")).getId();
        entityManager.clear();
        Source source = sourceRepository.findById(id).orElseThrow();
        statistics.clear();

        source.changeLabels(List.of("IT", "공공"), Instant.now());
        sourceRepository.flush();

        // 통째로 지우고 다시 넣지(recreate) 않고, 빠진 "경제"를 지우고 "공공"을 더한다.
        assertThat(statistics.getCollectionRecreateCount()).isZero();
        assertThat(statistics.getCollectionUpdateCount()).isEqualTo(1);
        entityManager.clear();
        assertThat(sourceRepository.findById(id).orElseThrow().getLabels()).containsExactly("IT", "공공");
    }
}
