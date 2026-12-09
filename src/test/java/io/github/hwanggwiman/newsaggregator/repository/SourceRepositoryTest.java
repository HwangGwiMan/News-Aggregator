package io.github.hwanggwiman.newsaggregator.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import java.time.Instant;

@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class SourceRepositoryTest {

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    TestEntityManager em;

    @Test
    void savesAndReloadsSource() {
        Source saved = sourceRepository.save(new Source("테스트 RSS", SourceType.RSS, "https://example.com/rss", Instant.now()));
        // 1차 캐시를 비워야 실제로 DB에서 다시 읽는다.
        em.flush();
        em.clear();

        Source found = sourceRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getName()).isEqualTo("테스트 RSS");
        assertThat(found.getType()).isEqualTo(SourceType.RSS);
        assertThat(found.getUrl()).isEqualTo("https://example.com/rss");
        assertThat(found.isEnabled()).isTrue();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void disableIsPersisted() {
        Source source = sourceRepository.save(new Source("테스트 RSS", SourceType.RSS, "https://example.com/rss", Instant.now()));
        source.disable();
        em.flush();
        em.clear();

        assertThat(sourceRepository.findById(source.getId()).orElseThrow().isEnabled()).isFalse();
    }

    @Test
    void rejectsDuplicateUrl() {
        sourceRepository.saveAndFlush(new Source("소스 A", SourceType.RSS, "https://example.com/rss", Instant.now()));

        assertThatThrownBy(() ->
                sourceRepository.saveAndFlush(new Source("소스 B", SourceType.RSS, "https://example.com/rss", Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
