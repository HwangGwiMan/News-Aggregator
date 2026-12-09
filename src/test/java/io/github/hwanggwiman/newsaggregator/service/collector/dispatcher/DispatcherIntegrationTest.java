package io.github.hwanggwiman.newsaggregator.service.collector.dispatcher;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.config.CollectorSchedulerConfig;
import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.HtmlSelectorsDto;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.HttpRobotsPolicy;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 테스트 서버(정상 피드 / 404)와 Testcontainers PostgreSQL로 Dispatcher 한 번 실행을 처음부터 끝까지 확인한다.
 * 스케줄러는 꺼져 있으므로(build.gradle.kts) dispatchDue()를 직접 부른다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DispatcherIntegrationTest {

    @Autowired
    Dispatcher dispatcher;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    ApplicationContext context;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    SourceService sourceService;

    @Autowired
    HttpRobotsPolicy robotsPolicy;

    private final TestHttpServer server = new TestHttpServer()
            .respondWithResource("/feed.xml", "application/rss+xml", "/feeds/collector-feed.xml")
            .respondWithResource("/list/today", "text/html; charset=UTF-8", "/pages/news-list.html")
            .respond("/gone.xml", 404, "text/plain", new byte[0]);

    @AfterEach
    void tearDown() {
        server.close();
        // 테스트 서버는 매번 새 포트를 쓰지만, 운영체제가 같은 포트를 다시 줄 수 있어 이전 테스트의 robots.txt가 남지 않게 한다.
        robotsPolicy.clearCache();
        itemRepository.deleteAllInBatch();
        sourceRepository.deleteAllInBatch();
    }

    private Source save(String name, SourceType type, String url) {
        return sourceRepository.save(new Source(name, type, url, Instant.now()));
    }

    @Test
    void schedulerIsDisabledInTests() {
        assertThat(context.getBeansOfType(CollectorSchedulerConfig.class)).isEmpty();
    }

    @Test
    void collectsDueSourcesAndRecordsResults() {
        Long okId = save("정상", SourceType.RSS, server.url("/feed.xml")).getId();
        Long goneId = save("404", SourceType.RSS, server.url("/gone.xml")).getId();
        // 아직 Adapter가 없는 유형: 예상 못 한 오류도 실패로 기록되고 다른 소스 수집은 계속돼야 한다.
        Long apiId = save("API", SourceType.API, server.url("/api.json")).getId();
        Source disabled = save("꺼짐", SourceType.RSS, server.url("/feed.xml?disabled"));
        disabled.disable();
        sourceRepository.save(disabled);

        Instant before = Instant.now();
        DispatchResult result = dispatcher.dispatchDue();
        Instant after = Instant.now();

        assertThat(result).isEqualTo(new DispatchResult(3, 1, 2));
        assertThat(itemRepository.count()).isEqualTo(2);

        Source ok = sourceRepository.findById(okId).orElseThrow();
        assertThat(ok.getConsecutiveFailures()).isZero();
        assertThat(ok.getLastError()).isNull();
        assertThat(ok.getLastFetchedAt()).isBetween(before, after);
        assertThat(ok.getNextFetchAt()).isBetween(before.plus(minutes(30)), after.plus(minutes(30)));

        Source gone = sourceRepository.findById(goneId).orElseThrow();
        assertThat(gone.getConsecutiveFailures()).isEqualTo(1);
        // 사용자용 메시지 그대로, 앞에 클래스 이름 없이
        assertThat(gone.getLastError()).isEqualTo("가져오기 실패 [" + server.url("/gone.xml") + "]: HTTP 404");
        // 실패 1회: 주기(30분) × 2
        assertThat(gone.getNextFetchAt()).isBetween(before.plus(minutes(60)), after.plus(minutes(60)));

        Source api = sourceRepository.findById(apiId).orElseThrow();
        assertThat(api.getConsecutiveFailures()).isEqualTo(1);
        assertThat(api.getLastError()).isEqualTo("이 소스 유형을 수집할 Adapter가 없음: API");
    }

    /** 다음 수집 시각을 지나간 것으로 바꿔, 주기를 기다리지 않고 다시 수집 대상이 되게 한다. */
    private void makeDue(Long sourceId) {
        jdbcTemplate.update("update source set next_fetch_at = now() - interval '1 minute' where id = ?", sourceId);
    }

    @Test
    void unchangedFeedIsSkippedWith304() {
        String etag = "\"v1\"";
        String lastModified = "Wed, 02 Dec 2026 10:00:00 GMT";
        byte[] feed = TestHttpServer.readResource("/feeds/collector-feed.xml");
        List<Integer> statuses = new CopyOnWriteArrayList<>();
        // ETag가 같으면 304, 아니면 200 + ETag/Last-Modified를 주는 서버
        server.handle("/etag.xml", exchange -> {
            if (etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                statuses.add(304);
                TestHttpServer.send(exchange, 304, null, new byte[0]);
            } else {
                statuses.add(200);
                exchange.getResponseHeaders().set("ETag", etag);
                exchange.getResponseHeaders().set("Last-Modified", lastModified);
                TestHttpServer.send(exchange, 200, "application/rss+xml", feed);
            }
        });
        Long id = save("ETag", SourceType.RSS, server.url("/etag.xml")).getId();

        // 1회차: 200을 받아 기사를 저장하고, 조건부 요청 값을 기록한다.
        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
        Source afterFirst = sourceRepository.findById(id).orElseThrow();
        assertThat(afterFirst.getEtag()).isEqualTo(etag);
        assertThat(afterFirst.getLastModified()).isEqualTo(lastModified);
        assertThat(itemRepository.count()).isEqualTo(2);

        // 2회차: 같은 ETag를 보내 304를 받는다. 성공으로 기록하고, 값과 기사는 그대로.
        makeDue(id);
        Instant before = Instant.now();
        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
        Instant after = Instant.now();

        assertThat(statuses).containsExactly(200, 304);
        assertThat(itemRepository.count()).isEqualTo(2);
        Source afterSecond = sourceRepository.findById(id).orElseThrow();
        assertThat(afterSecond.getEtag()).isEqualTo(etag);
        assertThat(afterSecond.getLastModified()).isEqualTo(lastModified);
        assertThat(afterSecond.getConsecutiveFailures()).isZero();
        assertThat(afterSecond.getNextFetchAt()).isBetween(before.plus(minutes(30)), after.plus(minutes(30)));
    }

    @Test
    void storedValidatorsAreClearedWhenServerStopsSendingThem() {
        Source source = new Source("정상", SourceType.RSS, server.url("/feed.xml"), Instant.now());
        source.updateCacheValidators("\"stale\"", "Mon, 01 Jan 2024 00:00:00 GMT");
        Long id = sourceRepository.save(source).getId();

        // /feed.xml은 조건부 요청을 모르는 서버: 항상 200, ETag/Last-Modified 없음
        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));

        Source reloaded = sourceRepository.findById(id).orElseThrow();
        assertThat(reloaded.getEtag()).isNull();
        assertThat(reloaded.getLastModified()).isNull();
    }

    @Test
    void failureKeepsStoredValidators() {
        Source source = new Source("404", SourceType.RSS, server.url("/gone.xml"), Instant.now());
        source.updateCacheValidators("\"v1\"", null);
        Long id = sourceRepository.save(source).getId();

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));

        assertThat(sourceRepository.findById(id).orElseThrow().getEtag()).isEqualTo("\"v1\"");
    }

    /**
     * 피드 서버가 응답하기 직전에 API로 URL을 바꾼다 = "수집하는 도중 URL이 바뀐" 상황.
     * 받은 결과는 옛 URL의 것이므로 기록하지 않고, 새 URL은 바로 수집 대상으로 남아 있어야 한다.
     */
    private void changeUrlThenRespond(String path, AtomicLong sourceId, int status, byte[] body) {
        server.handle(path, exchange -> {
            sourceService.update(sourceId.get(), new SourceUpdateRequest(null, server.url("/feed.xml"), null, null, null, null));
            exchange.getResponseHeaders().set("ETag", "\"old-url\"");
            TestHttpServer.send(exchange, status, "application/rss+xml", body);
        });
    }

    @Test
    void successForPreviousUrlIsNotRecorded() {
        AtomicLong id = new AtomicLong();
        changeUrlThenRespond("/moving.xml", id, 200, TestHttpServer.readResource("/feeds/collector-feed.xml"));
        id.set(save("이사 중", SourceType.RSS, server.url("/moving.xml")).getId());
        Instant before = Instant.now();

        dispatcher.dispatchDue();

        Source source = sourceRepository.findById(id.get()).orElseThrow();
        assertThat(source.getUrl()).isEqualTo(server.url("/feed.xml"));
        assertThat(source.getEtag()).isNull();               // 옛 URL의 ETag를 새 URL에 붙이지 않음
        assertThat(source.getLastFetchedAt()).isNull();
        assertThat(source.getNextFetchAt()).isBetween(before, Instant.now()); // URL을 바꿀 때 당긴 그대로
        // 그래서 다음 실행에서 새 URL을 바로 수집한다
        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
    }

    @Test
    void failureForPreviousUrlIsNotRecorded() {
        AtomicLong id = new AtomicLong();
        changeUrlThenRespond("/moving.xml", id, 500, new byte[0]);
        id.set(save("이사 중", SourceType.RSS, server.url("/moving.xml")).getId());

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));

        Source source = sourceRepository.findById(id.get()).orElseThrow();
        assertThat(source.getConsecutiveFailures()).isZero(); // 옛 URL의 실패를 새 URL의 실패로 세지 않음
        assertThat(source.getLastError()).isNull();
    }

    // ---- HTML 소스 ----

    private static final HtmlSelectors SELECTORS =
            new HtmlSelectors("ul.news > li", "a.headline", null, "p.lead", "time", "Asia/Seoul");

    @Test
    void collectsHtmlSource() {
        Long id = sourceRepository.save(
                new Source("HTML", SourceType.HTML, server.url("/list/today"), SELECTORS, Instant.now())).getId();

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));

        // 기사 요소 4개 중 링크 없는 하나는 Normalizer가 건너뛴다. 제목의 &amp;는 Normalizer가 &로 바꾼다.
        assertThat(jdbcTemplate.queryForList("select title from item", String.class))
                .containsExactlyInAnyOrder("첫 번째 & 기사", "두 번째 기사", "상대 경로 기사");
        assertThat(jdbcTemplate.queryForObject(
                "select url from item where title = '상대 경로 기사'", String.class))
                .isEqualTo(server.url("/list/detail/4"));
        assertThat(jdbcTemplate.queryForObject(
                "select summary from item where title = '첫 번째 & 기사'", String.class))
                .isEqualTo("첫 기사 요약");
        assertThat(sourceRepository.findById(id).orElseThrow().getConsecutiveFailures()).isZero();
    }

    @Test
    void relativeLinksOfRedirectedHtmlSourceUseFinalUrl() {
        // 등록한 주소(localhost/old/home)가 다른 호스트·경로(127.0.0.1/list/today)로 옮겨 간 사이트
        server.handle("/old/home", exchange -> {
            exchange.getResponseHeaders().set("Location", server.url("/list/today"));
            TestHttpServer.send(exchange, 301, null, new byte[0]);
        });
        sourceRepository.save(new Source("HTML", SourceType.HTML,
                server.url("/old/home").replace("127.0.0.1", "localhost"), SELECTORS, Instant.now()));

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));

        // 등록한 주소 기준이면 localhost/news/1, localhost/old/detail/4가 된다
        assertThat(jdbcTemplate.queryForList("select url from item", String.class)).containsExactlyInAnyOrder(
                server.url("/news/1"),
                "https://other.example.org/story?id=2",
                server.url("/list/detail/4"));
    }

    @Test
    void noMatchingItemsIsRecordedAsFailure() {
        HtmlSelectors wrong = new HtmlSelectors("div.article-list > article", null, null, null, null, null);
        Long id = sourceRepository.save(new Source("HTML", SourceType.HTML, server.url("/list/today"), wrong, Instant.now())).getId();

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));

        Source source = sourceRepository.findById(id).orElseThrow();
        assertThat(source.getConsecutiveFailures()).isEqualTo(1);
        assertThat(source.getLastError()).startsWith("기사 선택자에 맞는 요소가 없음").contains("div.article-list > article");
        assertThat(itemRepository.count()).isZero();
    }

    /**
     * 페이지를 응답하기 직전에 API로 선택자를 바꾼다. 받은 결과는 옛 선택자로 해석한 것이므로 기록하지 않는다.
     * 기록하면 옛 ETag가 남아, 다음 요청이 304를 받고 새 선택자는 페이지가 바뀔 때까지 적용되지 않는다.
     */
    @Test
    void resultForPreviousSelectorsIsNotRecorded() {
        AtomicLong id = new AtomicLong();
        HtmlSelectorsDto changed = new HtmlSelectorsDto("ul.news li", "a.headline", null, null, null, null);
        server.handle("/changing.html", exchange -> {
            sourceService.update(id.get(), new SourceUpdateRequest(null, null, null, null, changed, null));
            exchange.getResponseHeaders().set("ETag", "\"old-selectors\"");
            TestHttpServer.send(exchange, 200, "text/html", TestHttpServer.readResource("/pages/news-list.html"));
        });
        id.set(sourceRepository.save(
                new Source("HTML", SourceType.HTML, server.url("/changing.html"), SELECTORS, Instant.now())).getId());
        Instant before = Instant.now();

        dispatcher.dispatchDue();

        Source source = sourceRepository.findById(id.get()).orElseThrow();
        assertThat(source.getHtmlSelectors()).isEqualTo(changed.toDomain());
        assertThat(source.getEtag()).isNull();
        assertThat(source.getLastFetchedAt()).isNull();
        assertThat(source.getNextFetchAt()).isBetween(before, Instant.now()); // 선택자를 바꿀 때 당긴 그대로
    }

    // ---- robots.txt ----

    @Test
    void unexpectedErrorIsRecordedWithoutInternalMessage() {
        // 저장 단계에서 DB가 거부하게 만든다. Spring DB 예외 메시지에는 SQL과 넣으려던 행 전체가 들어간다.
        jdbcTemplate.execute("alter table item add constraint test_reject_all check (false) not valid");
        try {
            Long id = save("RSS", SourceType.RSS, server.url("/feed.xml")).getId();

            assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));

            // last_error는 GET /api/sources로 누구에게나 보이므로 고정 문구만 (원인은 서버 로그에)
            assertThat(sourceRepository.findById(id).orElseThrow().getLastError())
                    .isEqualTo("내부 오류로 수집 실패 (DataIntegrityViolationException)");
        } finally {
            jdbcTemplate.execute("alter table item drop constraint test_reject_all");
        }
    }

    private void robotsTxt(String content) {
        server.respond("/robots.txt", 200, "text/plain", content.getBytes(StandardCharsets.UTF_8));
    }

    // ---- robots.txt: 리다이렉트된 주소 ----

    private void redirect(TestHttpServer from, String path, String location) {
        from.handle(path, exchange -> {
            exchange.getResponseHeaders().set("Location", location);
            TestHttpServer.send(exchange, 301, null, new byte[0]);
        });
    }

    /** path로 온 요청 수를 세며 목록 페이지를 응답한다. 0이면 "요청하지 않았다". */
    private static AtomicInteger countingPage(TestHttpServer target, String path) {
        AtomicInteger requests = new AtomicInteger();
        target.handle(path, exchange -> {
            requests.incrementAndGet();
            TestHttpServer.send(exchange, 200, "text/html", TestHttpServer.readResource("/pages/news-list.html"));
        });
        return requests;
    }

    @Test
    void redirectToPathDisallowedByRobotsTxtIsNotRequested() {
        // 등록한 /list/start는 허용이지만 옮겨 간 /private/list는 금지
        robotsTxt("User-agent: *\nDisallow: /private/\n");
        AtomicInteger targetRequests = countingPage(server, "/private/list");
        redirect(server, "/list/start", "/private/list");
        Long id = sourceRepository.save(
                new Source("HTML", SourceType.HTML, server.url("/list/start"), SELECTORS, Instant.now())).getId();

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));

        assertThat(targetRequests).hasValue(0);
        assertThat(itemRepository.count()).isZero();
        // 등록한 주소가 아니라 옮겨 간 주소가 막혔다는 것을 알 수 있게
        assertThat(sourceRepository.findById(id).orElseThrow().getLastError())
                .startsWith("리다이렉트된 주소(")
                .contains("리다이렉트된 주소(" + server.url("/private/list") + ")")
                .contains(server.url("/robots.txt"));
    }

    @Test
    void redirectToOtherOriginIsCheckedAgainstItsOwnRobotsTxt() {
        // 다른 출처(포트가 다른 테스트 서버)로 옮겨 간다. 등록한 쪽의 robots.txt는 없음(= 허용), 옮겨 간 쪽은 전부 금지
        try (TestHttpServer other = new TestHttpServer()) {
            other.respond("/robots.txt", 200, "text/plain", "User-agent: *\nDisallow: /\n".getBytes(StandardCharsets.UTF_8));
            AtomicInteger targetRequests = countingPage(other, "/list/today");
            redirect(server, "/moved", other.url("/list/today"));
            Long id = sourceRepository.save(
                    new Source("HTML", SourceType.HTML, server.url("/moved"), SELECTORS, Instant.now())).getId();

            assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));

            assertThat(targetRequests).hasValue(0);
            // 어느 사이트의 규칙인지 알 수 있게 옮겨 간 쪽의 robots.txt 주소가 남는다
            assertThat(sourceRepository.findById(id).orElseThrow().getLastError())
                    .startsWith("리다이렉트된 주소(")
                    .contains(other.url("/robots.txt"));
        }
    }

    @Test
    void redirectToOtherOriginAllowedByItsRobotsTxtIsCollected() {
        try (TestHttpServer other = new TestHttpServer()) {
            other.respond("/robots.txt", 200, "text/plain",
                    "User-agent: *\nDisallow: /private/\n".getBytes(StandardCharsets.UTF_8));
            countingPage(other, "/list/today");
            redirect(server, "/moved", other.url("/list/today"));
            sourceRepository.save(new Source("HTML", SourceType.HTML, server.url("/moved"), SELECTORS, Instant.now()));

            assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
            assertThat(itemRepository.count()).isEqualTo(3);
        }
    }

    @Test
    void redirectedRssFeedIsNotCheckedAgainstRobotsTxt() {
        robotsTxt("User-agent: *\nDisallow: /\n");
        redirect(server, "/old-feed.xml", "/feed.xml");
        save("RSS", SourceType.RSS, server.url("/old-feed.xml"));

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
    }

    @Test
    void redirectedRobotsTxtDoesNotCheckRobotsTxtAgain() {
        // robots.txt 요청 자신은 확인 없이 보낸다. 확인을 붙이면 robots.txt를 받으려고 robots.txt를 확인하게 된다
        redirect(server, "/robots.txt", "/real-robots.txt");
        server.respond("/real-robots.txt", 200, "text/plain",
                "User-agent: *\nDisallow: /private/\n".getBytes(StandardCharsets.UTF_8));
        AtomicInteger targetRequests = countingPage(server, "/private/list");
        redirect(server, "/list/start", "/private/list");
        sourceRepository.save(new Source("HTML", SourceType.HTML, server.url("/list/start"), SELECTORS, Instant.now()));

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));
        // 옮겨 간 robots.txt의 규칙이 적용된다
        assertThat(targetRequests).hasValue(0);
    }

    @Test
    void htmlPageDisallowedByRobotsTxtIsNotRequestedAndRecordedAsFailure() {
        robotsTxt("User-agent: *\nDisallow: /list/\n");
        AtomicInteger pageRequests = new AtomicInteger();
        server.handle("/list/blocked", exchange -> {
            pageRequests.incrementAndGet();
            TestHttpServer.send(exchange, 200, "text/html", TestHttpServer.readResource("/pages/news-list.html"));
        });
        Long id = sourceRepository.save(
                new Source("HTML", SourceType.HTML, server.url("/list/blocked"), SELECTORS, Instant.now())).getId();

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 0, 1));

        assertThat(pageRequests).hasValue(0);
        assertThat(itemRepository.count()).isZero();
        Source source = sourceRepository.findById(id).orElseThrow();
        assertThat(source.getConsecutiveFailures()).isEqualTo(1);
        assertThat(source.getLastError())
                .startsWith("robots.txt가 이 페이지 수집을 허용하지 않음")
                .contains(server.url("/robots.txt"));
        // 자동으로 끄지 않는다: 사이트가 허용을 바꾸면 다음 수집에서 다시 된다.
        assertThat(source.isEnabled()).isTrue();
    }

    @Test
    void htmlPageAllowedByRobotsTxtIsCollected() {
        robotsTxt("User-agent: *\nDisallow: /admin/\n");
        sourceRepository.save(new Source("HTML", SourceType.HTML, server.url("/list/today"), SELECTORS, Instant.now()));

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
        assertThat(itemRepository.count()).isEqualTo(3);
    }

    /** RSS 피드는 사이트가 가져가라고 내놓은 것이라 robots.txt를 보지 않는다. */
    @Test
    void rssFeedIsCollectedRegardlessOfRobotsTxt() {
        robotsTxt("User-agent: *\nDisallow: /\n");
        save("정상", SourceType.RSS, server.url("/feed.xml"));

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(1, 1, 0));
        assertThat(itemRepository.count()).isEqualTo(2);
    }

    @Test
    void sourcesAreNotCollectedAgainUntilNextFetchTime() {
        save("정상", SourceType.RSS, server.url("/feed.xml"));
        dispatcher.dispatchDue();

        assertThat(dispatcher.dispatchDue()).isEqualTo(new DispatchResult(0, 0, 0));
    }

    private static Duration minutes(long minutes) {
        return Duration.ofMinutes(minutes);
    }
}
