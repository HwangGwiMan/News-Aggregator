package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import java.util.List;
import java.util.Objects;

/**
 * HTML 목록 페이지에서 꺼낸 결과.
 *
 * @param matchedCount 기사 선택자(itemSelector)에 맞은 요소 수. HtmlAdapter.MAX_ITEMS를 넘을 수 있다
 * @param articles     앞에서부터 최대 MAX_ITEMS개의 기사. i번째 기사는 맞은 요소 중 i번째(0부터)에서 꺼낸 것
 */
public record HtmlExtraction(int matchedCount, List<RawArticle> articles) {

    public HtmlExtraction {
        articles = List.copyOf(Objects.requireNonNull(articles, "articles"));
    }
}
