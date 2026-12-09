package io.github.hwanggwiman.newsaggregator.service.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.HtmlSelectorsDto;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.support.LockWaits;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 실제 PostgreSQL에서 소스 관리 규칙을 확인한다. 테스트 트랜잭션이 없으므로(롤백 없음) 끝나면 직접 지운다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SourceServiceIntegrationTest {

    private static final String URL = "https://example.com/rss";

    @Autowired
    SourceService sourceService;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    @AfterEach
    void cleanUp() {
        sourceRepository.deleteAllInBatch();
    }

    private SourceResponse create(String name, String url) {
        return sourceService.create(new SourceCreateRequest(name, SourceType.RSS, url, null, null, null));
    }

    private static SourceUpdateRequest rename(String name) {
        return new SourceUpdateRequest(name, null, null, null, null, null);
    }

    private static SourceUpdateRequest changeUrl(String url) {
        return new SourceUpdateRequest(null, url, null, null, null, null);
    }

    /** 수집을 몇 번 한 것처럼 상태를 만들어 둔다: 실패 1회, 조건부 요청 값 있음, 다음 수집은 한 시간 뒤. */
    private void simulateCollected(Long id) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Source source = sourceRepository.findById(id).orElseThrow();
            source.recordFailure(Instant.now(), "HTTP 500");
            source.updateCacheValidators("\"v1\"", "Wed, 02 Dec 2026 10:00:00 GMT");
        });
    }

    // ---- HTML 소스 ----

    private static final HtmlSelectorsDto SELECTORS =
            new HtmlSelectorsDto("ul.news > li", " ", null, "p.lead", "time", "Asia/Seoul");

    private SourceResponse createHtml(HtmlSelectorsDto selectors) {
        return sourceService.create(new SourceCreateRequest("HTML 소스", SourceType.HTML, URL, null, selectors, null));
    }

    private static SourceUpdateRequest changeSelectors(HtmlSelectorsDto selectors) {
        return new SourceUpdateRequest(null, null, null, null, selectors, null);
    }

    @Test
    void createHtmlSourceStoresSelectors() {
        SourceResponse created = createHtml(SELECTORS);

        // 빈 선택자는 "기본값 사용"(null)으로 저장된다.
        HtmlSelectorsDto expected = new HtmlSelectorsDto("ul.news > li", null, null, "p.lead", "time", "Asia/Seoul");
        assertThat(created.type()).isEqualTo(SourceType.HTML);
        assertThat(created.html()).isEqualTo(expected);
        assertThat(sourceService.find(created.id()).html()).isEqualTo(expected);
    }

    @Test
    void rssSourceHasNoSelectors() {
        assertThat(create("내 피드", URL).html()).isNull();
    }

    @Test
    void changingSelectorsResetsCollectState() {
        Long id = createHtml(SELECTORS).id();
        simulateCollected(id);
        HtmlSelectorsDto fixed = new HtmlSelectorsDto("div.list article", "h2 a", null, null, null, null);
        Instant before = Instant.now();

        SourceResponse updated = sourceService.update(id, changeSelectors(fixed));

        assertThat(updated.html()).isEqualTo(fixed);
        assertThat(updated.consecutiveFailures()).isZero();
        assertThat(updated.lastError()).isNull();
        assertThat(updated.nextFetchAt()).isBetween(before, Instant.now());
        Source saved = sourceRepository.findById(id).orElseThrow();
        assertThat(saved.getEtag()).isNull();
        assertThat(saved.getLastModified()).isNull();
    }

    @Test
    void sameSelectorsKeepCollectState() {
        Long id = createHtml(SELECTORS).id();
        simulateCollected(id);

        SourceResponse updated = sourceService.update(id, changeSelectors(SELECTORS));

        assertThat(updated.consecutiveFailures()).isEqualTo(1);
        assertThat(sourceRepository.findById(id).orElseThrow().getEtag()).isEqualTo("\"v1\"");
    }

    @Test
    void selectorsCannotBeSetOnRssSource() {
        Long id = create("내 피드", URL).id();

        assertThatThrownBy(() -> sourceService.update(id, changeSelectors(SELECTORS)))
                .isInstanceOf(HtmlSelectorsNotAllowedException.class);
        assertThat(sourceService.find(id).html()).isNull();
    }

    // ---- 등록 ----

    @Test
    void createAppliesDefaultsAndStripsInput() {
        Instant before = Instant.now().minusSeconds(5);

        SourceResponse created = create("  내 피드  ", "  " + URL + "  ");

        assertThat(created.id()).isNotNull();
        assertThat(created.name()).isEqualTo("내 피드");
        assertThat(created.url()).isEqualTo(URL);
        assertThat(created.enabled()).isTrue();
        assertThat(created.fetchIntervalMinutes()).isEqualTo(30);
        // 새 소스는 바로 수집 대상 (DB 기본값 now())
        assertThat(created.nextFetchAt()).isBetween(before, Instant.now().plusSeconds(5));
        assertThat(created.createdAt()).isNotNull();
        assertThat(created.updatedAt()).isNotNull();
        assertThat(sourceService.find(created.id())).isEqualTo(created);
    }

    @Test
    void createWithInterval() {
        SourceResponse created = sourceService.create(new SourceCreateRequest("내 피드", SourceType.RSS, URL, 60, null, null));

        assertThat(created.fetchIntervalMinutes()).isEqualTo(60);
    }

    @Test
    void createRejectsTypeWithoutAdapter() {
        assertThatThrownBy(() -> sourceService.create(
                new SourceCreateRequest("API", SourceType.API, "https://example.com/", null, null, null)))
                .isInstanceOf(UnsupportedSourceTypeException.class);
        assertThat(sourceRepository.count()).isZero();
    }

    @Test
    void createRejectsDuplicateUrl() {
        create("먼저", URL);

        assertThatThrownBy(() -> create("나중", " " + URL))
                .isInstanceOf(DuplicateSourceUrlException.class);
        assertThat(sourceRepository.count()).isEqualTo(1);
    }

    // ---- 한글 도메인 (#27) ----

    private static final String KOREAN_URL = "https://한글.kr/rss";
    private static final String PUNYCODE_URL = "https://xn--bj0bj06e.kr/rss";

    @Test
    void koreanDomainIsStoredAsPunycode() {
        SourceResponse created = create("한글 도메인", KOREAN_URL);

        assertThat(created.url()).isEqualTo(PUNYCODE_URL);
        assertThat(sourceRepository.findById(created.id()).orElseThrow().getUrl()).isEqualTo(PUNYCODE_URL);
    }

    @Test
    void koreanDomainAndItsPunycodeAreSameUrl() {
        create("한글로", KOREAN_URL);

        assertThatThrownBy(() -> create("punycode로", PUNYCODE_URL)).isInstanceOf(DuplicateSourceUrlException.class);
        assertThat(sourceRepository.count()).isEqualTo(1);
    }

    @Test
    void cannotTakeKoreanDomainUrlOfAnotherSource() {
        create("먼저", PUNYCODE_URL);
        Long id = create("나중", URL).id();

        assertThatThrownBy(() -> sourceService.update(id, changeUrl(KOREAN_URL)))
                .isInstanceOf(DuplicateSourceUrlException.class);
        assertThat(sourceService.find(id).url()).isEqualTo(URL);
    }

    /**
     * 사전 확인을 통과한 뒤에 다른 요청이 같은 URL을 먼저 저장한 경우: DB unique 제약조건이 막고, 그 예외를 409용 예외로 바꾼다.
     * 다른 트랜잭션이 같은 URL을 넣고 아직 커밋하지 않은 상태를 만들면, 이쪽은 사전 확인(미커밋 행은 안 보임)을 통과하고
     * INSERT에서 상대의 커밋을 기다리게 된다. 그 대기를 확인한 뒤 상대를 커밋시킨다.
     */
    @Test
    void duplicateRaceIsCaughtByDbConstraint() throws Exception {
        CountDownLatch otherInserted = new CountDownLatch(1);
        CountDownLatch releaseOther = new CountDownLatch(1);
        CompletableFuture<Void> other = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    sourceRepository.saveAndFlush(new Source("다른 요청", SourceType.RSS, URL, Instant.now()));
                    otherInserted.countDown();
                    LockWaits.await(releaseOther);
                }));
        LockWaits.await(otherInserted);

        CompletableFuture<SourceResponse> mine = CompletableFuture.supplyAsync(() -> create("내 요청", URL));
        LockWaits.awaitBlockedOnLock(jdbcTemplate);
        releaseOther.countDown();
        other.get(10, TimeUnit.SECONDS);

        assertThatThrownBy(mine::join)
                .isInstanceOf(CompletionException.class)
                .hasCauseInstanceOf(DuplicateSourceUrlException.class);
        assertThat(sourceRepository.findAll()).extracting(Source::getName).containsExactly("다른 요청");
    }

    // ---- 조회 ----

    @Test
    void findAllIsOrderedById() {
        Long first = create("b", "https://example.com/b").id();
        Long second = create("a", "https://example.com/a").id();

        assertThat(sourceService.findAll()).extracting(SourceResponse::id).containsExactly(first, second);
    }

    @Test
    void unknownIdIsNotFound() {
        assertThatThrownBy(() -> sourceService.find(-1L)).isInstanceOf(SourceNotFoundException.class);
        assertThatThrownBy(() -> sourceService.update(-1L, rename("x"))).isInstanceOf(SourceNotFoundException.class);
        assertThatThrownBy(() -> sourceService.fetchNow(-1L)).isInstanceOf(SourceNotFoundException.class);
    }

    // ---- 수정 ----

    @Test
    void updateChangesOnlyGivenFields() {
        SourceResponse created = create("내 피드", URL);

        SourceResponse updated = sourceService.update(created.id(), rename("  새 이름 "));

        assertThat(updated.name()).isEqualTo("새 이름");
        assertThat(updated.url()).isEqualTo(created.url());
        assertThat(updated.fetchIntervalMinutes()).isEqualTo(created.fetchIntervalMinutes());
        assertThat(updated.enabled()).isTrue();
        assertThat(updated.updatedAt()).isAfterOrEqualTo(created.updatedAt());
    }

    @Test
    void updateIntervalAndEnabled() {
        Long id = create("내 피드", URL).id();

        SourceResponse updated = sourceService.update(id, new SourceUpdateRequest(null, null, 120, false, null, null));

        assertThat(updated.fetchIntervalMinutes()).isEqualTo(120);
        assertThat(updated.enabled()).isFalse();
        assertThat(sourceService.update(id, new SourceUpdateRequest(null, null, null, true, null, null)).enabled()).isTrue();
    }

    @Test
    void changingUrlResetsStateOfPreviousUrl() {
        Long id = create("내 피드", URL).id();
        simulateCollected(id);
        Instant before = Instant.now();

        SourceResponse updated = sourceService.update(id, changeUrl("https://example.com/new-rss"));

        assertThat(updated.url()).isEqualTo("https://example.com/new-rss");
        assertThat(updated.consecutiveFailures()).isZero();
        assertThat(updated.lastError()).isNull();
        assertThat(updated.nextFetchAt()).isBetween(before, Instant.now());
        Source saved = sourceRepository.findById(id).orElseThrow();
        assertThat(saved.getEtag()).isNull();
        assertThat(saved.getLastModified()).isNull();
    }

    @Test
    void sameUrlKeepsState() {
        Long id = create("내 피드", URL).id();
        simulateCollected(id);

        SourceResponse updated = sourceService.update(id, changeUrl(" " + URL + " "));

        assertThat(updated.consecutiveFailures()).isEqualTo(1);
        assertThat(sourceRepository.findById(id).orElseThrow().getEtag()).isEqualTo("\"v1\"");
    }

    @Test
    void cannotTakeUrlOfAnotherSource() {
        create("먼저", URL);
        Long id = create("나중", "https://example.com/other").id();

        assertThatThrownBy(() -> sourceService.update(id, changeUrl(URL)))
                .isInstanceOf(DuplicateSourceUrlException.class);
        assertThat(sourceService.find(id).url()).isEqualTo("https://example.com/other");
    }

    // ---- 지금 수집 ----

    @Test
    void fetchNowMovesNextFetchToNow() {
        Long id = create("내 피드", URL).id();
        simulateCollected(id);
        assertThat(sourceService.find(id).nextFetchAt()).isAfter(Instant.now().plus(Duration.ofMinutes(30)));
        Instant before = Instant.now();

        SourceResponse response = sourceService.fetchNow(id);

        assertThat(response.nextFetchAt()).isBetween(before, Instant.now());
        // 실패 기록은 그대로 둔다. 다음 수집 결과가 판단한다
        assertThat(response.consecutiveFailures()).isEqualTo(1);
    }
}
