package io.github.hwanggwiman.newsaggregator.service.collector;

import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewRequest;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewResponse;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.HtmlAdapter;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.HtmlExtraction;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchOutcome;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.Fetcher;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsPolicy;
import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.ArticleNormalizer;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.InvalidArticleException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * HTML 선택자 미리보기: 등록하기 전에 "이 URL과 선택자로 무엇이 수집되는지"를 보여 준다.
 *
 * <p>SourceCollector와 같은 단계를 같은 순서로 거치고 저장만 하지 않는다:
 * robots.txt 확인(리다이렉트된 주소 포함) → Fetcher → HtmlAdapter → Normalizer. 정리 규칙을 흉내 내지 않고 실제 Normalizer를 써야
 * 화면에 보이는 것과 실제로 저장되는 것이 같다.
 *
 * <p>트랜잭션이 없다: DB를 쓰지 않으므로 외부 HTTP를 기다리는 동안 DB 연결을 붙잡지 않는다.
 * 저장하지 않으므로 "한 소스는 한 곳에서만 수집" 규칙(Dispatcher의 선점)과도 부딪히지 않는다.
 *
 * <p>실패(소스 실패와 같은 예외)는 그대로 던지고, 상태 코드는 ApiExceptionHandler가 정한다:
 * RobotsDisallowedException·AdapterException·내부 주소 → 422, 그 밖의 FetchException → 502.
 */
@Service
public class HtmlPreviewService {

    private final RobotsPolicy robotsPolicy;
    private final Fetcher fetcher;
    private final HtmlAdapter htmlAdapter;
    private final ArticleNormalizer normalizer;

    public HtmlPreviewService(RobotsPolicy robotsPolicy, Fetcher fetcher, HtmlAdapter htmlAdapter,
            ArticleNormalizer normalizer) {
        this.robotsPolicy = robotsPolicy;
        this.fetcher = fetcher;
        this.htmlAdapter = htmlAdapter;
        this.normalizer = normalizer;
    }

    public HtmlPreviewResponse preview(HtmlPreviewRequest request) {
        // 등록(SourceService)과 같은 형태로 바꿔서 요청한다: 앞뒤 공백 제거, 한글 도메인은 punycode
        String url = Source.toAsciiHost(request.url().strip());
        HtmlSelectors selectors = request.html().toDomain();

        robotsPolicy.check(url);
        FetchResult fetched = fetchWithoutValidators(url);
        // 실제 수집(HtmlAdapter.adapt)과 같은 기준: 리다이렉트됐으면 받은 페이지 주소
        String baseUrl = fetched.baseUrl(url);
        HtmlExtraction extraction = htmlAdapter.extract(baseUrl, selectors, fetched);

        List<HtmlPreviewResponse.Article> articles = new ArrayList<>();
        List<HtmlPreviewResponse.Skipped> skipped = new ArrayList<>();
        List<RawArticle> raws = extraction.articles();
        for (int i = 0; i < raws.size(); i++) {
            int position = i + 1;
            try {
                NormalizedArticle article = normalizer.normalize(raws.get(i));
                articles.add(new HtmlPreviewResponse.Article(position, article.title(), article.url(),
                        article.summary(), article.publishedAt()));
            } catch (InvalidArticleException e) {
                skipped.add(new HtmlPreviewResponse.Skipped(position, e.getUrl(), e.getReason()));
            }
        }
        return new HtmlPreviewResponse(
                baseUrl.equals(url) ? null : baseUrl,
                extraction.matchedCount(),
                HtmlAdapter.MAX_ITEMS,
                articles.size(),
                sample(articles),
                skipped.size(),
                sample(skipped));
    }

    /** 미리보기는 저장된 조건부 요청 값이 없으므로 늘 200(본문)을 기대한다. */
    private FetchResult fetchWithoutValidators(String url) {
        // 실제 수집과 같이 리다이렉트된 주소도 요청하기 전에 robots.txt로 확인한다.
        return switch (fetcher.fetch(url, CacheValidators.NONE, robotsPolicy::checkRedirect)) {
            case FetchOutcome.Modified(FetchResult result) -> result;
            // 조건부 헤더를 보내지 않으면 HttpFetcher가 304를 FetchException으로 바꾸므로 오지 않는다.
            case FetchOutcome.NotModified() -> throw new FetchException(url, "HTTP 304 (조건부 요청을 보내지 않음)");
        };
    }

    private static <T> List<T> sample(List<T> all) {
        return all.subList(0, Math.min(all.size(), HtmlPreviewResponse.SAMPLE_SIZE));
    }
}
