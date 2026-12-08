package io.github.hwanggwiman.newsaggregator.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuthPropertiesTest {

    /** caddy hash-password가 만든 해시와 다른 bcrypt 표기. */
    @ParameterizedTest
    @ValueSource(strings = {
        "$2a$14$ByxjItg2ZI3hG3YbfKvvxei5G7e3TKdZg3kYj8wwNzEcTlV6yE6Cm",
        "$2b$10$ByxjItg2ZI3hG3YbfKvvxei5G7e3TKdZg3kYj8wwNzEcTlV6yE6Cm",
        "$2y$04$ByxjItg2ZI3hG3YbfKvvxei5G7e3TKdZg3kYj8wwNzEcTlV6yE6Cm",
    })
    void acceptsBcryptHashes(String hash) {
        assertThatCode(() -> new AuthProperties("owner", hash).requireBcryptHash()).doesNotThrowAnyException();
    }

    /**
     * 비밀번호 자체, compose가 $ 뒤를 지워 깨진 해시("a14" 등), 다른 알고리즘. 메시지에 값을 넣지 않는다:
     * 비밀번호를 잘못 넣었다면 시작 실패 로그에 남기 때문.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "my-secret-password",
        "a14",
        "$2a$14",
        "$2a$14$ByxjItg2ZI3hG3YbfKvvxei5G7e3TKdZg3kYj8wwNzEcTlV6yE6C",
        "$2x$14$ByxjItg2ZI3hG3YbfKvvxei5G7e3TKdZg3kYj8wwNzEcTlV6yE6Cm",
        "{bcrypt}$2a$14$ByxjItg2ZI3hG3YbfKvvxei5G7e3TKdZg3kYj8wwNzEcTlV6yE6Cm",
        "$argon2id$v=19$m=16384,t=2,p=1$c2FsdA$aGFzaA",
    })
    void rejectsOtherValuesWithoutEchoingThem(String value) {
        assertThatThrownBy(() -> new AuthProperties("owner", value).requireBcryptHash())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AUTH_PASSWORDHASH")
                .hasMessageNotContaining(value);
    }
}
