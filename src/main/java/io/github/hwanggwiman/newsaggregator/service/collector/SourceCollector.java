package io.github.hwanggwiman.newsaggregator.service.collector;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.SourceAdapter;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.Fetcher;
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
 * <p>실패 처리:
 * <ul>
 *   <li>기사 하나가 잘못됨(InvalidArticleException): 그 기사만 건너뛰고 기록한 뒤 계속</li>
 *   <li>소스 전체 실패(FetchException, AdapterException): 아무것도 저장하지 않고 그대로 던짐</li>
 * </ul>
 */
@Service
public class SourceCollector {

    private static final Logger log = LoggerFactory.getLogger(SourceCollector.class);

    private final Fetcher fetcher;
    private final Map<SourceType, SourceAdapter> adapters;
    private final ArticleNormalizer normalizer;
    private final ArticleStore store;

    /** 스프링이 등록된 모든 SourceAdapter 빈을 List로 넣어 준다. */
    public SourceCollector(
            Fetcher fetcher, List<SourceAdapter> adapters, ArticleNormalizer normalizer, ArticleStore store) {
        this.fetcher = fetcher;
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

    public CollectResult collect(Source source) {
        SourceAdapter adapter = adapters.get(source.getType());
        if (adapter == null) {
            throw new IllegalStateException("지원하지 않는 소스 유형: " + source.getType());
        }

        FetchResult fetched = fetcher.fetch(source.getUrl());
        List<RawArticle> rawArticles = adapter.adapt(fetched);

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
        CollectResult result = new CollectResult(
                rawArticles.size(), skipped, saved.inserted(), saved.duplicates());
        log.info("수집 완료 (소스 id={}, {}): {}", source.getId(), source.getName(), result);
        return result;
    }
}
