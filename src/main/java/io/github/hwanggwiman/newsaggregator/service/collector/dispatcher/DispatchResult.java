package io.github.hwanggwiman.newsaggregator.service.collector.dispatcher;

/**
 * Dispatcher 한 번 실행의 결과.
 *
 * @param claimed   이번에 선점한 소스 수
 * @param succeeded 수집에 성공한 소스 수
 * @param failed    수집에 실패한 소스 수
 */
public record DispatchResult(int claimed, int succeeded, int failed) {
}
