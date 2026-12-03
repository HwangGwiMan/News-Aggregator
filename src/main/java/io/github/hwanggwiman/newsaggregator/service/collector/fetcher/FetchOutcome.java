package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import java.util.Objects;

/**
 * Fetcher의 결과: 새 본문을 받았거나(Modified), 지난번과 같아서 본문이 없거나(NotModified) 둘 중 하나.
 *
 * <p>sealed interface로 만든 이유:
 * <ul>
 *   <li>"304인데 body가 null"처럼 섞인 상태를 타입으로 막는다. NotModified에는 body가 아예 없다.</li>
 *   <li>switch로 나눌 때 경우를 빠뜨리면 컴파일 오류가 난다(Java 21 패턴 매칭의 완전성 검사).</li>
 * </ul>
 */
public sealed interface FetchOutcome {

    /** 200 응답: 본문과 다음 조건부 요청에 쓸 값. */
    record Modified(FetchResult result) implements FetchOutcome {

        public Modified {
            Objects.requireNonNull(result, "result");
        }
    }

    /** 304 응답: 지난번 수집 뒤로 바뀐 것이 없다. */
    record NotModified() implements FetchOutcome {
    }
}
