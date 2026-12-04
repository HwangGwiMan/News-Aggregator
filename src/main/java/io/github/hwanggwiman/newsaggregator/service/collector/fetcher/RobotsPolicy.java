package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

/**
 * 수집하려는 URL을 사이트의 robots.txt가 허용하는지 확인한다 (RFC 9309).
 * SourceCollector가 확인 대상 유형(SourceType.respectsRobotsTxt)일 때 Fetcher보다 먼저 부른다.
 */
@FunctionalInterface
public interface RobotsPolicy {

    /**
     * 허용이면 아무 일도 하지 않는다.
     *
     * @throws RobotsDisallowedException robots.txt가 금지하거나, robots.txt를 가져올 수 없을 때(서버 오류 등 = 명세상 전부 금지)
     */
    void check(String url);
}
