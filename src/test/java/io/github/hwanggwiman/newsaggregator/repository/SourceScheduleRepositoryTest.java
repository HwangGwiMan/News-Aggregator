package io.github.hwanggwiman.newsaggregator.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** V2/V3 마이그레이션의 수집 일정·조건부 요청 컬럼과 선점 쿼리. */
@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class SourceScheduleRepositoryTest {

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    TestEntityManager em;

    @Autowired
    JdbcTemplate jdbcTemplate;

    private Source save(String name) {
        return sourceRepository.save(new Source(name, SourceType.RSS, "https://example.com/" + name));
    }

    @Test
    void newSourceIsDueImmediatelyUsingDbDefault() {
        Instant before = Instant.now().minusSeconds(60);

        Source source = save("new");

        // INSERT에서 빠진 next_fetch_at을 DB 기본값 now()로 채우고, Hibernate가 다시 읽어 왔다.
        assertThat(source.getNextFetchAt()).isAfter(before).isBefore(Instant.now().plusSeconds(60));
    }

    @Test
    void findsOnlyEnabledAndDueSourcesInOrder() {
        Instant now = Instant.now();
        Source older = save("older");
        older.recordSuccess(now.minus(Duration.ofHours(3)));      // 다음 수집: 2시간 30분 전
        Source newer = save("newer");
        newer.recordSuccess(now.minus(Duration.ofHours(2)));      // 다음 수집: 1시간 30분 전
        Source notYet = save("not-yet");
        notYet.recordSuccess(now);                                 // 다음 수집: 30분 뒤
        Source disabled = save("disabled");
        disabled.recordSuccess(now.minus(Duration.ofHours(5)));
        disabled.disable();
        em.flush();

        assertThat(sourceRepository.findDueForUpdate(now, 10))
                .extracting(Source::getName)
                .containsExactly("older", "newer");
    }

    @Test
    void respectsLimit() {
        Instant now = Instant.now();
        save("a").recordSuccess(now.minus(Duration.ofHours(3)));
        save("b").recordSuccess(now.minus(Duration.ofHours(2)));
        em.flush();

        assertThat(sourceRepository.findDueForUpdate(now, 1))
                .extracting(Source::getName)
                .containsExactly("a");
    }

    /** V3 컬럼 길이가 Java 쪽 상한(CacheValidators.MAX_LENGTH)과 맞는지: 상한 길이의 값이 그대로 저장돼야 한다. */
    @Test
    void cacheValidatorColumnsHoldMaxLength() {
        String max = "a".repeat(CacheValidators.MAX_LENGTH);
        Source source = save("validators");
        source.updateCacheValidators(max, max);
        em.flush();
        em.clear();

        Source reloaded = sourceRepository.findById(source.getId()).orElseThrow();
        assertThat(reloaded.getEtag()).isEqualTo(max);
        assertThat(reloaded.getLastModified()).isEqualTo(max);
    }

    @ParameterizedTest
    @ValueSource(ints = {Source.MIN_FETCH_INTERVAL_MINUTES - 1, Source.MAX_FETCH_INTERVAL_MINUTES + 1})
    void dbRejectsIntervalOutOfJavaRange(int minutes) {
        Long id = save("interval").getId();
        em.flush();

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update source set fetch_interval_minutes = ? where id = ?", minutes, id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {Source.MIN_FETCH_INTERVAL_MINUTES, Source.MAX_FETCH_INTERVAL_MINUTES})
    void dbAcceptsIntervalAtJavaBounds(int minutes) {
        Long id = save("interval").getId();
        em.flush();

        assertThat(jdbcTemplate.update(
                "update source set fetch_interval_minutes = ? where id = ?", minutes, id)).isEqualTo(1);
    }
}
