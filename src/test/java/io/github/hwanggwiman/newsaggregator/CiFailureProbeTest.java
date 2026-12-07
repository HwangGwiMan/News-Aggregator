package io.github.hwanggwiman.newsaggregator;

import static org.assertj.core.api.Assertions.fail;

import org.junit.jupiter.api.Test;

/** CI의 실패 경로(테스트 리포트 업로드)를 확인하려고 일부러 실패시키는 테스트. 확인 뒤 바로 되돌린다. */
class CiFailureProbeTest {

    @Test
    void failsOnPurpose() {
        fail("CI 실패 경로 확인용");
    }
}
