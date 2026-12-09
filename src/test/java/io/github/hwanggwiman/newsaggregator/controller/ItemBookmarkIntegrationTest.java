package io.github.hwanggwiman.newsaggregator.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.repository.ItemBookmarkRepository;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 즐겨찾기를 실제 앱 전체(보안 설정, 컨트롤러, DB)로 확인한다: 추가 → 목록 → 해제.
 * 로그인·CSRF를 요청마다 직접 붙여, 바꾸는 요청에 CSRF 토큰이 필요한 것도 본다.
 * (규칙 자체는 서비스·컨트롤러 테스트가 자세히 본다)
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ItemBookmarkIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    ItemBookmarkRepository bookmarkRepository;

    @Autowired
    TransactionTemplate tx;

    long sourceId;
    long itemId;

    @BeforeEach
    void setUp() {
        // 이 테스트 클래스는 DB를 다른 통합 테스트와 나눠 쓰므로 URL과 dedup_key를 겹치지 않게 만든다
        String unique = Long.toString(System.nanoTime());
        Source source = sourceRepository.save(
                new Source("즐겨찾기 테스트", SourceType.RSS, "https://bookmark-" + unique + ".example.com/rss", Instant.now()));
        sourceId = source.getId();
        String dedupKey = "%064d".formatted(Long.parseLong(unique));
        tx.executeWithoutResult(status -> itemRepository.insertIfAbsent(
                sourceId, "즐겨찾기할 기사", "https://example.com/" + unique, "https://example.com/" + unique,
                dedupKey, null, null, Instant.parse("2026-12-09T00:00:00Z"), Instant.parse("2026-12-09T00:00:00Z")));
        itemId = itemRepository.findByDedupKey(dedupKey).orElseThrow().getId();
    }

    private MvcTestResult bookmarkedItems() {
        return mvc.get().uri("/api/items?bookmarked=true&sourceId=" + sourceId).with(user("tester")).exchange();
    }

    @Test
    void bookmarkShowsUpInListAndUnbookmarkRemovesIt() {
        assertThat(mvc.put().uri("/api/items/" + itemId + "/bookmark").with(user("tester")).with(csrf()).exchange())
                .hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult list = bookmarkedItems();
        assertThat(list).hasStatusOk();
        assertThat(list).bodyJson().extractingPath("$.items[*].id").asArray().containsExactly((int) itemId);
        assertThat(list).bodyJson().extractingPath("$.items[0].bookmarked").isEqualTo(true);

        assertThat(mvc.delete().uri("/api/items/" + itemId + "/bookmark").with(user("tester")).with(csrf()).exchange())
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(bookmarkedItems()).bodyJson().extractingPath("$.items").asArray().isEmpty();
    }

    @Test
    void changingBookmarkWithoutCsrfTokenIs403() {
        assertThat(mvc.put().uri("/api/items/" + itemId + "/bookmark").with(user("tester")).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.delete().uri("/api/items/" + itemId + "/bookmark").with(user("tester")).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(bookmarkRepository.existsById(itemId)).isFalse();
    }
}
