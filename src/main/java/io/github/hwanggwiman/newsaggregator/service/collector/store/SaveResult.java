package io.github.hwanggwiman.newsaggregator.service.collector.store;

/**
 * 저장 단계의 결과. 수집 기록(몇 건 새로 들어왔는지)에 쓴다.
 *
 * @param inserted   새로 저장한 기사 수
 * @param duplicates 이미 있어서 건너뛴 기사 수
 */
public record SaveResult(int inserted, int duplicates) {

    public int total() {
        return inserted + duplicates;
    }
}
