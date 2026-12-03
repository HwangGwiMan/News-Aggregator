package io.github.hwanggwiman.newsaggregator.service.collector;

/**
 * 소스 한 번 수집의 결과.
 *
 * @param fetched    피드에서 읽은 기사 수
 * @param skipped    Normalizer가 거부해 건너뛴 기사 수 (제목 없음, URL 오류 등)
 * @param inserted   새로 저장한 기사 수
 * @param duplicates 이미 있어서 건너뛴 기사 수
 */
public record CollectResult(int fetched, int skipped, int inserted, int duplicates) {
}
