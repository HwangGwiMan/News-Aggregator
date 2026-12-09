package io.github.hwanggwiman.newsaggregator.service.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.RssAdapter;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DedupKeyGenerator;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DefaultArticleNormalizer;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.UrlNormalizer;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * HTML을 한 번 더 이스케이프한 피드(#49)를 실제 RSS Adapter → Normalizer로 지나가게 한다.
 * CDATA·엔티티를 ROME이 어떤 글로 넘기는지까지 포함해 확인하기 위해 정리 규칙만 따로 보지 않는다.
 */
class DoubleEscapedFeedTest {

    private final RssAdapter adapter = new RssAdapter();
    private final DefaultArticleNormalizer normalizer = new DefaultArticleNormalizer(
            new UrlNormalizer(), new DedupKeyGenerator(), Clock.systemUTC());

    @Test
    void summariesHaveNoLiteralTags() {
        FetchResult fetched = new FetchResult(TestHttpServer.readResource("/feeds/double-escaped.xml"),
                "application/rss+xml; charset=UTF-8");

        List<String> summaries = adapter.adapt(new Source("피드", SourceType.RSS, "https://escaped.example.com/rss", Instant.now()),
                fetched).stream().map(normalizer::normalize).map(NormalizedArticle::summary).toList();

        assertThat(summaries).containsExactly(
                "1. 최근 경기 흐름을 살펴본다", // CDATA 안에 이스케이프한 HTML
                "1. 물가와 환율", // CDATA 없이 두 번 이스케이프
                "1. 정상 요약", // 정상 HTML은 지금과 같음
                "</p> 닫는 태그와 <span class=\"x\"> 사용법"); // 진짜 HTML 안에서 태그를 글자로 설명한 것은 그대로
    }
}
