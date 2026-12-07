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

    /**
     * 리다이렉트로 옮겨 간 주소를 요청하기 전에 확인한다. 판단은 {@link #check}와 같고, 실패 메시지에 리다이렉트됐다는 사실과
     * 옮겨 간 주소를 넣는 것만 다르다 (사용자는 처음 보는 주소의 robots.txt만 보고는 왜 막혔는지 알기 어렵다).
     * 부르는 쪽은 {@code robotsPolicy::checkRedirect}를 {@link RedirectCheck}로 Fetcher에 넘긴다.
     *
     * <p>기본 구현은 {@link #check}를 그대로 부른다 (테스트용 가짜를 람다로 만들 수 있게).
     *
     * @param redirectedUrl 리다이렉트로 다음에 요청할 주소
     * @throws RobotsDisallowedException {@link #check}와 같은 경우
     */
    default void checkRedirect(String redirectedUrl) {
        check(redirectedUrl);
    }
}
