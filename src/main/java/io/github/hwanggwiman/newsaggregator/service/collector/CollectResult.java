package io.github.hwanggwiman.newsaggregator.service.collector;

import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import java.util.Objects;

/**
 * 소스 한 번 수집의 결과.
 *
 * @param fetched     피드에서 읽은 기사 수
 * @param skipped     Normalizer가 거부해 건너뛴 기사 수 (제목 없음, URL 오류 등)
 * @param inserted    새로 저장한 기사 수
 * @param duplicates  이미 있어서 건너뛴 기사 수
 * @param notModified 서버가 304로 답해 아무것도 처리하지 않았는지
 * @param validators  다음 조건부 요청에 쓸 값 (200 응답에서 받은 것). notModified면 NONE이고 쓰지 않는다
 */
public record CollectResult(
        int fetched, int skipped, int inserted, int duplicates, boolean notModified, CacheValidators validators) {

    public CollectResult {
        Objects.requireNonNull(validators, "validators");
    }

    public static CollectResult modified(
            int fetched, int skipped, int inserted, int duplicates, CacheValidators validators) {
        return new CollectResult(fetched, skipped, inserted, duplicates, false, validators);
    }

    public static CollectResult notModifiedResult() {
        return new CollectResult(0, 0, 0, 0, true, CacheValidators.NONE);
    }
}
