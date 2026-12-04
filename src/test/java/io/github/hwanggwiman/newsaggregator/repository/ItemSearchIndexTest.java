package io.github.hwanggwiman.newsaggregator.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * V5의 trigram 인덱스가 검색 조건(한글 ILIKE '%단어%' + ESCAPE)에 실제로 쓰일 수 있는지 실행 계획으로 확인한다.
 *
 * <p>테스트 데이터는 몇 건뿐이라 PostgreSQL은 인덱스보다 전체 읽기(Seq Scan)를 고른다. 그래서 이 트랜잭션에서만
 * 전체 읽기를 끄고(set local), 그래도 인덱스를 쓸 수 없으면 계획에 인덱스 이름이 나오지 않는 것으로 판단한다.
 * (연산자 클래스가 다르거나 조건 식이 인덱스와 다르면 이렇게 걸러진다)
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class ItemSearchIndexTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    private String explain(String sql) {
        // @DataJpaTest의 트랜잭션 안이라 JdbcTemplate도 같은 연결을 쓴다. set local은 이 트랜잭션에만 적용된다.
        jdbcTemplate.execute("set local enable_seqscan = off");
        return String.join("\n", jdbcTemplate.queryForList("explain " + sql, String.class));
    }

    @Test
    void titleAndSummarySearchUseTrigramIndexes() {
        String plan = explain("""
                select id from item
                where title ilike '%성장률%' escape '\\' or summary ilike '%성장률%' escape '\\'
                """);

        assertThat(plan).contains("item_title_trgm_idx").contains("item_summary_trgm_idx");
    }

    @Test
    void escapedWildcardsStillUseIndex() {
        assertThat(explain("select id from item where title ilike '%100\\%%' escape '\\'"))
                .contains("item_title_trgm_idx");
    }

    @Test
    void indexesAreGinWithTrigramOperatorClass() {
        List<String> definitions = jdbcTemplate.queryForList(
                "select indexdef from pg_indexes where tablename = 'item' and indexname like '%trgm%' order by indexname",
                String.class);

        assertThat(definitions).hasSize(2).allSatisfy(def -> assertThat(def).contains("USING gin").contains("gin_trgm_ops"));
    }
}
