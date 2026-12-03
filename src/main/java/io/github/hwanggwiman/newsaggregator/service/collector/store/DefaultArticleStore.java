package io.github.hwanggwiman.newsaggregator.service.collector.store;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DefaultArticleStore implements ArticleStore {

    private final ItemRepository itemRepository;
    private final Clock clock;

    public DefaultArticleStore(ItemRepository itemRepository, Clock clock) {
        this.itemRepository = itemRepository;
        this.clock = clock;
    }

    /**
     * 소스 한 번 수집분을 한 트랜잭션으로 저장한다.
     * 중복은 예외 없이 처리되므로, 여기서 나는 예외는 DB 장애 같은 예상 못 한 문제뿐이다.
     * 그때는 일부만 저장된 상태를 남기지 않고 전부 롤백해서, 다음 수집에서 다시 시도하게 한다.
     */
    @Override
    @Transactional
    public SaveResult saveAll(Source source, List<NormalizedArticle> articles) {
        Long sourceId = Objects.requireNonNull(source.getId(), "저장되지 않은 소스");
        // 한 번 수집분은 같은 수집 시각을 갖는다.
        Instant now = clock.instant();

        int inserted = 0;
        for (NormalizedArticle article : articles) {
            inserted += itemRepository.insertIfAbsent(
                    sourceId,
                    article.title(),
                    article.url(),
                    article.canonicalUrl(),
                    article.dedupKey(),
                    article.summary(),
                    article.author(),
                    article.publishedAt(),
                    now);
        }
        return new SaveResult(inserted, articles.size() - inserted);
    }
}
