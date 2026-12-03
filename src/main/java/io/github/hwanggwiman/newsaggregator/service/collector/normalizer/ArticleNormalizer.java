package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;

/** 수집 파이프라인의 Normalizer 단계: Adapter가 만든 기사를 검증하고 정리한다. */
public interface ArticleNormalizer {

    /**
     * @throws InvalidArticleException 저장할 수 없는 기사일 때 (제목 없음, URL 오류 등).
     *                                 파이프라인은 이 기사를 건너뛰고 기록한다.
     */
    NormalizedArticle normalize(RawArticle article);
}
