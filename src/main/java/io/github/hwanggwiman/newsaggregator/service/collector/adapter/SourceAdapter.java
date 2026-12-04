package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import java.util.List;

/**
 * 수집 파이프라인의 Adapter 단계: 소스 형식의 원본 데이터를 공통 모델(RawArticle)로 바꾼다.
 * 새 소스 유형을 지원하려면 이 인터페이스의 구현체(스프링 빈)를 하나 추가한다.
 */
public interface SourceAdapter {

    /** 이 Adapter가 처리하는 소스 유형. 유형마다 Adapter는 하나만 등록할 수 있다. */
    SourceType supportedType();

    /**
     * 값의 검증과 정리는 하지 않는다(Normalizer의 일). 꺼낸 값을 그대로 담는다.
     *
     * @param source  수집하는 소스. 소스별 설정(HTML 선택자)과 상대 링크의 기준 URL이 필요한 Adapter가 쓴다
     * @param fetched Fetcher가 받은 응답
     * @throws AdapterException 원본 형식이 깨져 읽을 수 없거나 기사를 찾을 수 없을 때
     */
    List<RawArticle> adapt(Source source, FetchResult fetched);
}
