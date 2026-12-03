package io.github.hwanggwiman.newsaggregator.service.collector.store;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import java.util.List;

/** 수집 파이프라인의 Item 저장 단계: 정리된 기사를 중복 없이 저장한다. */
public interface ArticleStore {

    /**
     * 소스 한 번 수집분을 저장한다. 이미 있는 기사(같은 dedupKey)는 건너뛰고 기존 행을 바꾸지 않는다.
     *
     * @param source   기사를 가져온 소스 (DB에 저장된 상태여야 한다)
     * @param articles Normalizer를 통과한 기사들
     */
    SaveResult saveAll(Source source, List<NormalizedArticle> articles);
}
