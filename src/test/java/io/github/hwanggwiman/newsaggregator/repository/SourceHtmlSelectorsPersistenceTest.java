package io.github.hwanggwiman.newsaggregator.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.Instant;

/**
 * 선택자 설정이 jsonb로 저장되고 record로 다시 읽히는지(Hibernate + Jackson 3), DB 제약조건이 규칙을 지키는지 확인한다.
 * 제약조건은 엔티티 검사를 거치지 않도록 SQL로 직접 넣어 본다.
 */
@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class SourceHtmlSelectorsPersistenceTest {

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    EntityManager entityManager;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void selectorsRoundTripThroughJsonb() {
        HtmlSelectors selectors = new HtmlSelectors("ul.news > li", "a.headline", null, "p.lead", "time", "Asia/Seoul");
        Long id = sourceRepository.saveAndFlush(
                new Source("HTML", SourceType.HTML, "https://example.com/news", selectors, Instant.now())).getId();
        entityManager.clear(); // 1차 캐시를 비워 DB에서 다시 읽게 한다

        assertThat(sourceRepository.findById(id).orElseThrow().getHtmlSelectors()).isEqualTo(selectors);
        // DB에는 record 필드 이름 그대로의 JSON 객체로 들어 있다(마이그레이션의 CHECK가 이 이름을 쓴다).
        assertThat(jdbcTemplate.queryForObject(
                "select html_selectors ->> 'itemSelector' from source where id = ?", String.class, id))
                .isEqualTo("ul.news > li");
        assertThat(jdbcTemplate.queryForObject(
                "select jsonb_typeof(html_selectors) from source where id = ?", String.class, id))
                .isEqualTo("object");
    }

    @Test
    void otherTypesStoreNull() {
        Long id = sourceRepository.saveAndFlush(new Source("RSS", SourceType.RSS, "https://example.com/rss", Instant.now())).getId();

        assertThat(jdbcTemplate.queryForObject(
                "select html_selectors is null from source where id = ?", Boolean.class, id)).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "HTML | null                          | source_html_selectors_check",
            "RSS  | {\"itemSelector\": \"li\"}    | source_html_selectors_check",
            "HTML | {\"linkSelector\": \"a\"}     | source_html_item_selector_check",
            "HTML | {\"itemSelector\": 3}         | source_html_item_selector_check",
    })
    void dbConstraintsRejectMismatchedSelectors(String type, String json, String constraint) {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "insert into source (name, type, url, html_selectors, next_fetch_at)"
                        + " values ('x', ?, 'https://example.com/x', ?::jsonb, now())",
                type, json))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }
}
