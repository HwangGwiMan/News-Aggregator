package io.github.hwanggwiman.newsaggregator.service.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.SourceAdapter;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchOutcome;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.Fetcher;
import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DedupKeyGenerator;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DefaultArticleNormalizer;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.UrlNormalizer;
import io.github.hwanggwiman.newsaggregator.service.collector.store.ArticleStore;
import io.github.hwanggwiman.newsaggregator.service.collector.store.SaveResult;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 단계 연결 로직만 확인하는 단위 테스트. Fetcher, Adapter, Store는 가짜로 바꿔 끼운다.
 * 단계마다 인터페이스로 나눠 둔 덕분에 HTTP나 DB 없이 연결 로직을 검증할 수 있다.
 */
class SourceCollectorTest {

    private final Source rssSource = new Source("RSS 소스", SourceType.RSS, "https://example.com/rss");
    private final DefaultArticleNormalizer normalizer =
            new DefaultArticleNormalizer(new UrlNormalizer(), new DedupKeyGenerator(), Clock.systemUTC());

    /** 저장 요청을 기록만 하는 가짜 저장소. */
    private final List<List<NormalizedArticle>> savedBatches = new ArrayList<>();
    private final ArticleStore recordingStore = (source, articles) -> {
        savedBatches.add(articles);
        return new SaveResult(articles.size(), 0);
    };

    private static final CacheValidators RECEIVED = new CacheValidators("\"v2\"", null);
    private final Fetcher okFetcher = (url, validators) ->
            new FetchOutcome.Modified(new FetchResult(new byte[0], null, RECEIVED));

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
        SourceCollector collector = new SourceCollector(okFetcher, List.of(adapter), normalizer, recordingStore);

        CollectResult result = collector.collect(rssSource);

        assertThat(result).isEqualTo(CollectResult.modified(3, 2, 1, 0, RECEIVED));
        assertThat(savedBatches).singleElement().satisfies(batch ->
                assertThat(batch).extracting(NormalizedArticle::title).containsExactly("정상"));
    }

    @Test
    void fetchFailureSavesNothing() {
        Fetcher failingFetcher = (url, validators) -> {
            throw new FetchException(url, "HTTP 500");
        };
        SourceCollector collector = new SourceCollector(
                failingFetcher, List.of(fixedAdapter(SourceType.RSS, List.of())), normalizer, recordingStore);

        assertThatThrownBy(() -> collector.collect(rssSource)).isInstanceOf(FetchException.class);
        assertThat(savedBatches).isEmpty();
    }

    @Test
    void unsupportedSourceTypeFails() {
        SourceCollector collector = new SourceCollector(
                okFetcher, List.of(fixedAdapter(SourceType.RSS, List.of())), normalizer, recordingStore);
        Source apiSource = new Source("API 소스", SourceType.API, "https://example.com/");

        assertThatThrownBy(() -> collector.collect(apiSource))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("API");
    }

    @Test
    void twoAdaptersForSameTypeFailAtStartup() {
        List<SourceAdapter> adapters = List.of(
                fixedAdapter(SourceType.RSS, List.of()), fixedAdapter(SourceType.RSS, List.of()));

        assertThatThrownBy(() -> new SourceCollector(okFetcher, adapters, normalizer, recordingStore))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSS");
    }

    @Test
    void notModifiedSkipsAdapterAndStore() {
        List<CacheValidators> sent = new ArrayList<>();
        Fetcher notModifiedFetcher = (url, validators) -> {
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
        SourceCollector collector = new SourceCollector(
                notModifiedFetcher, List.of(failingAdapter), normalizer, recordingStore);

        CollectResult result = collector.collect(rssSource);

        assertThat(result).isEqualTo(CollectResult.notModifiedResult());
        assertThat(savedBatches).isEmpty();
        // 소스에 저장된 값을 그대로 Fetcher에 넘긴다.
        assertThat(sent).containsExactly(new CacheValidators("\"v1\"", "Wed, 02 Dec 2026 10:00:00 GMT"));
    }
}
