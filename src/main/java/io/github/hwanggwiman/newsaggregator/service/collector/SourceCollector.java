package io.github.hwanggwiman.newsaggregator.service.collector;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.AdapterException;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.SourceAdapter;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchOutcome;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.Fetcher;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RedirectCheck;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsPolicy;
import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.ArticleNormalizer;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.InvalidArticleException;
import io.github.hwanggwiman.newsaggregator.service.collector.store.ArticleStore;
import io.github.hwanggwiman.newsaggregator.service.collector.store.SaveResult;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 소스 하나를 한 번 수집한다: Fetcher → Adapter → Normalizer → Item 저장.
 *
 * <p>이 메서드 전체에는 트랜잭션을 걸지 않는다. HTTP 요청을 기다리는 동안 DB 연결을 붙잡지 않도록,
 * 트랜잭션은 저장 단계(ArticleStore)에서만 연다.
 *
 * <p>조건부 요청: 소스에 저장된 ETag / Last-Modified를 보내고, 서버가 304로 답하면 Adapter부터 뒤 단계는 건너뛴다.
 * 새로 받은 값은 결과(CollectResult)에 담아 돌려줄 뿐 여기서 저장하지 않는다. 기사 저장이 끝난 뒤 Dispatcher가 기록한다.
 *
 * <p>robots.txt: 확인 대상 유형(SourceType.respectsRobotsTxt, 지금은 HTML)이면 Fetcher보다 먼저 RobotsPolicy로 확인한다.
 * 리다이렉트되면 옮겨 간 주소도 요청하기 전에 확인한다(Fetcher에 robotsPolicy::checkRedirect를 RedirectCheck로 넘김).
 * 금지면 페이지를 요청하지 않고 RobotsDisallowedException(소스 실패)을 던진다.
 *
 * <p>실패 처리:
 * <ul>
 *   <li>기사 하나가 잘못됨(InvalidArticleException): 그 기사만 건너뛰고 기록한 뒤 계속</li>
 *   <li>소스 전체 실패(RobotsDisallowedException, FetchException, AdapterException): 아무것도 저장하지 않고 그대로 던짐</li>
 * </ul>
 */
@Service
public class SourceCollector {

    private static final Logger log = LoggerFactory.getLogger(SourceCollector.class);

    private final Fetcher fetcher;
    private final RobotsPolicy robotsPolicy;
    private final Map<SourceType, SourceAdapter> adapters;
    private final ArticleNormalizer normalizer;
    private final ArticleStore store;

    /** 스프링이 등록된 모든 SourceAdapter 빈을 List로 넣어 준다. */
    public SourceCollector(Fetcher fetcher, RobotsPolicy robotsPolicy, List<SourceAdapter> adapters,
            ArticleNormalizer normalizer, ArticleStore store) {
        this.fetcher = fetcher;
        this.robotsPolicy = robotsPolicy;
        this.adapters = indexByType(adapters);
        this.normalizer = normalizer;
        this.store = store;
    }

    /** 같은 유형의 Adapter가 둘이면 어느 쪽을 쓸지 모호하므로, 앱 시작 시점에 바로 실패시킨다. */
    private static Map<SourceType, SourceAdapter> indexByType(List<SourceAdapter> adapters) {
        Map<SourceType, SourceAdapter> byType = new EnumMap<>(SourceType.class);
        for (SourceAdapter adapter : adapters) {
            SourceAdapter existing = byType.putIfAbsent(adapter.supportedType(), adapter);
            if (existing != null) {
                throw new IllegalStateException("소스 유형 " + adapter.supportedType() + "의 Adapter가 둘 이상: "
                        + existing.getClass().getSimpleName() + ", " + adapter.getClass().getSimpleName());
            }
        }
        return byType;
    }

    /** 이 유형을 수집할 Adapter가 있는지. 소스를 등록할 때 수집할 수 없는 유형을 미리 거르는 데 쓴다. */
    public boolean supports(SourceType type) {
        return adapters.containsKey(type);
    }

    public CollectResult collect(Source source) {
        SourceAdapter adapter = adapters.get(source.getType());
        if (adapter == null) {
            // Adapter 단계의 실패로 본다. 등록 때 거부하므로(supports) DB를 직접 고쳐야 생기는 경우지만,
            // Dispatcher가 last_error에 메시지를 그대로 남기는 예상한 실패로 두어 이유가 보이게 한다.
            throw new AdapterException("이 소스 유형을 수집할 Adapter가 없음: " + source.getType());
        }

        RedirectCheck redirectCheck = RedirectCheck.NONE;
        if (source.getType().respectsRobotsTxt()) {
            robotsPolicy.check(source.getUrl());
            redirectCheck = robotsPolicy::checkRedirect;
        }

        CacheValidators previous = new CacheValidators(source.getEtag(), source.getLastModified());
        // 패턴 매칭 switch: FetchOutcome이 sealed라 두 경우를 모두 다루지 않으면 컴파일되지 않는다.
        return switch (fetcher.fetch(source.getUrl(), previous, redirectCheck)) {
            case FetchOutcome.NotModified() -> {
                log.info("변경 없음 (소스 id={}, {}): 304", source.getId(), source.getName());
                yield CollectResult.notModifiedResult();
            }
            case FetchOutcome.Modified(FetchResult fetched) -> collectArticles(source, adapter, fetched);
        };
    }

    private CollectResult collectArticles(Source source, SourceAdapter adapter, FetchResult fetched) {
        List<RawArticle> rawArticles = adapter.adapt(source, fetched);

        List<NormalizedArticle> articles = new ArrayList<>(rawArticles.size());
        int skipped = 0;
        for (RawArticle raw : rawArticles) {
            try {
                articles.add(normalizer.normalize(raw));
            } catch (InvalidArticleException e) {
                skipped++;
                log.warn("기사 건너뜀 (소스 id={}): {}", source.getId(), e.getMessage());
            }
        }

        SaveResult saved = store.saveAll(source, articles);
        CollectResult result = CollectResult.modified(
                rawArticles.size(), skipped, saved.inserted(), saved.duplicates(), fetched.validators());
        log.info("수집 완료 (소스 id={}, {}): {}", source.getId(), source.getName(), result);
        return result;
    }
}
