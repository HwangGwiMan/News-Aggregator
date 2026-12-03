package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

/**
 * 수집 파이프라인의 Fetcher 단계: 소스에서 원본 데이터를 가져온다.
 * RSS/HTML/API 모두 HTTP GET이므로 구현은 하나(HttpFetcher)로 충분하다. 형식 차이는 Adapter가 맡는다.
 */
public interface Fetcher {

    /**
     * @param validators 지난번 응답에서 받은 값. 있으면 조건부 요청을 보내고, 바뀐 게 없으면 NotModified를 돌려준다.
     *                   처음 수집하거나 값이 없으면 CacheValidators.NONE
     * @throws FetchException 연결 실패, 타임아웃, 2xx/304가 아닌 응답, 크기 초과 등
     */
    FetchOutcome fetch(String url, CacheValidators validators);
}
