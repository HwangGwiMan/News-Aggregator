package io.github.hwanggwiman.newsaggregator.service.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.AdapterException;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.SourceAdapter;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchOutcome;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.Fetcher;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RedirectCheck;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsDisallowedException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsPolicy;
import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DedupKeyGenerator;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DefaultArticleNormalizer;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.UrlNormalizer;
import io.github.hwanggwiman.newsaggregator.service.collector.store.ArticleStore;
import io.github.hwanggwiman.newsaggregator.service.collector.store.SaveResult;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 단계 연결 로직만 확인하는 단위 테스트. Fetcher, Adapter, Store는 가짜로 바꿔 끼운다.
 * 단계마다 인터페이스로 나눠 둔 덕분에 HTTP나 DB 없이 연결 로직을 검증할 수 있다.
 */
class SourceCollectorTest {

    private final Source rssSource = new Source("RSS 소스", SourceType.RSS, "https://example.com/rss", Instant.now());
    private final DefaultArticleNormalizer normalizer =
            new DefaultArticleNormalizer(new UrlNormalizer(), new DedupKeyGenerator(), Clock.systemUTC());

    /** 저장 요청을 기록만 하는 가짜 저장소. */
    private final List<List<NormalizedArticle>> savedBatches = new ArrayList<>();
    private final ArticleStore recordingStore = (source, articles) -> {
        savedBatches.add(articles);
        return new SaveResult(articles.size(), 0);
    };

    private static final CacheValidators RECEIVED = new CacheValidators("\"v2\"", null);
    private final Fetcher okFetcher = (url, validators, redirectCheck) ->
            new FetchOutcome.Modified(new FetchResult(new byte[0], null, RECEIVED));

    /** robots.txt 확인을 늘 통과시키는 가짜 정책. robots.txt 자체는 HttpRobotsPolicyTest에서 본다. */
    private final RobotsPolicy allowAll = url -> { };

    private static SourceAdapter fixedAdapter(SourceType type, List<RawArticle> articles) {
        return new SourceAdapter() {
            @Override
            public SourceType supportedType() {
                return type;
            }

            @Override
            public List<RawArticle> adapt(Source source, FetchResult fetched) {
                return articles;
            }
        };
    }

    @Test
    void skipsInvalidArticlesAndSavesTheRest() {
        SourceAdapter adapter = fixedAdapter(SourceType.RSS, List.of(
                new RawArticle("정상", "https://example.com/1", null, null, null),
                new RawArticle("", "https://example.com/2", null, null, null),
                new RawArticle("잘못된 링크", "javascript:alert(1)", null, null, null)));
        SourceCollector collector = new SourceCollector(okFetcher, allowAll, List.of(adapter), normalizer, recordingStore);

        CollectResult result = collector.collect(rssSource);

        assertThat(result).isEqualTo(CollectResult.modified(3, 2, 1, 0, RECEIVED));
        assertThat(savedBatches).singleElement().satisfies(batch ->
                assertThat(batch).extracting(NormalizedArticle::title).containsExactly("정상"));
    }

    @Test
    void fetchFailureSavesNothing() {
        Fetcher failingFetcher = (url, validators, redirectCheck) -> {
            throw new FetchException(url, "HTTP 500");
        };
        SourceCollector collector = new SourceCollector(failingFetcher, allowAll, List.of(fixedAdapter(SourceType.RSS, List.of())), normalizer, recordingStore);

        assertThatThrownBy(() -> collector.collect(rssSource)).isInstanceOf(FetchException.class);
        assertThat(savedBatches).isEmpty();
    }

    @Test
    void unsupportedSourceTypeFails() {
        SourceCollector collector = new SourceCollector(okFetcher, allowAll, List.of(fixedAdapter(SourceType.RSS, List.of())), normalizer, recordingStore);
        Source apiSource = new Source("API 소스", SourceType.API, "https://example.com/", Instant.now());

        // Adapter 단계의 실패: Dispatcher가 last_error에 이유를 그대로 남기는 예상한 실패다
        assertThatThrownBy(() -> collector.collect(apiSource))
                .isInstanceOf(AdapterException.class)
                .hasMessage("이 소스 유형을 수집할 Adapter가 없음: API");
    }

    // ---- robots.txt ----

    private final Source htmlSource = new Source("HTML 소스", SourceType.HTML, "https://example.com/news",
            new HtmlSelectors("li", null, null, null, null, null), Instant.now());

    @Test
    void htmlSourceIsCheckedAgainstRobotsBeforeFetching() {
        List<String> events = new ArrayList<>();
        RobotsPolicy recordingPolicy = new RobotsPolicy() {
            @Override
            public void check(String url) {
                events.add("robots " + url);
            }

            @Override
            public void checkRedirect(String redirectedUrl) {
                events.add("robots(redirect) " + redirectedUrl);
            }
        };
        Fetcher recordingFetcher = (url, validators, redirectCheck) -> {
            events.add("fetch " + url);
            // 실제 Fetcher라면 리다이렉트를 따라가기 전에 부른다
            redirectCheck.check("https://www.example.com/moved");
            return okFetcher.fetch(url, validators);
        };
        SourceCollector collector = new SourceCollector(recordingFetcher, recordingPolicy,
                List.of(fixedAdapter(SourceType.HTML, List.of())), normalizer, recordingStore);

        collector.collect(htmlSource);

        // 첫 주소는 Fetcher 전에, 리다이렉트된 주소는 Fetcher에 넘긴 확인으로 (메시지가 다른 checkRedirect)
        assertThat(events).containsExactly("robots https://example.com/news", "fetch https://example.com/news",
                "robots(redirect) https://www.example.com/moved");
    }

    @Test
    void disallowedPageIsNotRequested() {
        List<String> fetched = new ArrayList<>();
        Fetcher recordingFetcher = (url, validators, redirectCheck) -> {
            fetched.add(url);
            return okFetcher.fetch(url, validators);
        };
        RobotsPolicy denyAll = url -> {
            throw new RobotsDisallowedException("robots.txt가 이 페이지 수집을 허용하지 않음");
        };
        SourceCollector collector = new SourceCollector(recordingFetcher, denyAll,
                List.of(fixedAdapter(SourceType.HTML, List.of())), normalizer, recordingStore);

        assertThatThrownBy(() -> collector.collect(htmlSource)).isInstanceOf(RobotsDisallowedException.class);
        assertThat(fetched).isEmpty();
        assertThat(savedBatches).isEmpty();
    }

    @Test
    void rssSourceIsNotCheckedAgainstRobots() {
        RobotsPolicy denyAll = url -> {
            throw new RobotsDisallowedException("호출되면 안 됨");
        };
        List<RedirectCheck> passed = new ArrayList<>();
        Fetcher recordingFetcher = (url, validators, redirectCheck) -> {
            passed.add(redirectCheck);
            return okFetcher.fetch(url, validators);
        };
        SourceCollector collector = new SourceCollector(recordingFetcher, denyAll,
                List.of(fixedAdapter(SourceType.RSS, List.of())), normalizer, recordingStore);

        assertThat(collector.collect(rssSource).notModified()).isFalse();
        // 리다이렉트된 주소도 확인하지 않는다
        assertThat(passed).containsExactly(RedirectCheck.NONE);
    }

    @Test
    void twoAdaptersForSameTypeFailAtStartup() {
        List<SourceAdapter> adapters = List.of(
                fixedAdapter(SourceType.RSS, List.of()), fixedAdapter(SourceType.RSS, List.of()));

        assertThatThrownBy(() -> new SourceCollector(okFetcher, allowAll, adapters, normalizer, recordingStore))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSS");
    }

    @Test
    void notModifiedSkipsAdapterAndStore() {
        List<CacheValidators> sent = new ArrayList<>();
        Fetcher notModifiedFetcher = (url, validators, redirectCheck) -> {
            sent.add(validators);
            return new FetchOutcome.NotModified();
        };
        SourceAdapter failingAdapter = new SourceAdapter() {
            @Override
            public SourceType supportedType() {
                return SourceType.RSS;
            }

            @Override
            public List<RawArticle> adapt(Source source, FetchResult fetched) {
                throw new AssertionError("304면 Adapter를 부르면 안 됨");
            }
        };
        rssSource.updateCacheValidators("\"v1\"", "Wed, 02 Dec 2026 10:00:00 GMT");
        SourceCollector collector = new SourceCollector(notModifiedFetcher, allowAll, List.of(failingAdapter), normalizer, recordingStore);

        CollectResult result = collector.collect(rssSource);

        assertThat(result).isEqualTo(CollectResult.notModifiedResult());
        assertThat(savedBatches).isEmpty();
        // 소스에 저장된 값을 그대로 Fetcher에 넘긴다.
        assertThat(sent).containsExactly(new CacheValidators("\"v1\"", "Wed, 02 Dec 2026 10:00:00 GMT"));
    }
}
