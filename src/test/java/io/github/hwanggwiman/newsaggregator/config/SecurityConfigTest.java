package io.github.hwanggwiman.newsaggregator.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class SecurityConfigTest {

    /** 없는 아이디일 때 비교하는 가짜 해시가 설정한 해시와 같은 비용이어야 응답 시간이 같다. */
    @Test
    void passwordEncoderUsesTheCostOfTheConfiguredHash() {
        String hash = new BCryptPasswordEncoder(5).encode("pw");

        BCryptPasswordEncoder encoder = SecurityConfig.passwordEncoderFor(hash);

        assertThat(encoder.encode("other")).startsWith("$2a$05$");
        assertThat(encoder.matches("pw", hash)).isTrue();
    }

    /** caddy hash-password는 $2a$14$를 만든다. 다른 표기($2b$, $2y$)의 해시도 비교할 수 있다. */
    @Test
    void acceptsOtherBcryptVersions() {
        String hash = new BCryptPasswordEncoder(4).encode("pw");

        for (String version : new String[] {"$2b$", "$2y$"}) {
            String other = version + hash.substring(4);
            assertThat(SecurityConfig.passwordEncoderFor(other).matches("pw", other)).as(version).isTrue();
        }
    }
}
