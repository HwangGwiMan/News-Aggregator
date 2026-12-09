package io.github.hwanggwiman.newsaggregator.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.JpaAuditingConfig;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import java.util.Arrays;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Java enum SourceType과 DB의 source_type_check 제약조건이 같은 값을 허용하는지 검증한다.
 * Hibernate의 ddl-auto=validate는 CHECK 제약조건까지는 비교하지 않으므로 직접 확인한다.
 * enum만 바꾸고 마이그레이션을 빠뜨리면(또는 그 반대) 이 테스트가 실패한다.
 */
@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class SourceTypeConstraintTest {

    private static final Pattern QUOTED_VALUE = Pattern.compile("'([^']+)'");

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void dbConstraintAllowsExactlyTheEnumValues() {
        // 예: CHECK (((type)::text = ANY ((ARRAY['RSS'::character varying, ...])::text[])))
        String definition = jdbcTemplate.queryForObject(
                "select pg_get_constraintdef(oid) from pg_constraint where conname = 'source_type_check'",
                String.class);

        Set<String> dbValues = QUOTED_VALUE.matcher(definition).results()
                .map(match -> match.group(1))
                .collect(Collectors.toSet());
        Set<String> enumValues = Arrays.stream(SourceType.values())
                .map(Enum::name)
                .collect(Collectors.toSet());

        assertThat(dbValues).isEqualTo(enumValues);
    }

    @Test
    void dbRejectsUnknownType() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "insert into source (name, type, url, next_fetch_at)"
                        + " values ('잘못된 소스', 'UNKNOWN', 'https://example.com/x', now())"))
                .isInstanceOf(DataIntegrityViolationException.class)
                // 다른 제약조건(NOT NULL 등)으로 실패한 것이 아닌지
                .hasMessageContaining("source_type_check");
    }
}
