package io.github.hwanggwiman.newsaggregator.config;

import jakarta.validation.constraints.NotBlank;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 로그인 계정 (auth.*). 쓰는 사람은 한 명이라 사용자 표 없이 설정으로 받는다.
 *
 * <p><b>기본값이 없다.</b> 값이 없거나 해시 형식이 틀리면 앱이 시작하지 않는다. 기본 계정을 두면 그대로 운영에 딸려 갈 수 있기 때문이다.
 * 환경변수로는 {@code AUTH_USERNAME}, {@code AUTH_PASSWORDHASH}.
 *
 * <p>해시 형식은 바인딩 검증({@code @Pattern})으로 보지 않고 {@link #requireBcryptHash()}로 본다. 바인딩 검증이 실패하면
 * Spring Boot가 시작 실패 로그에 <b>값을 그대로</b> 찍는데, 해시 자리에 비밀번호 자체를 넣는 실수를 하면 비밀번호가 로그에 남는다.
 *
 * @param username 아이디
 * @param passwordHash 비밀번호의 bcrypt 해시 ({@code $2a$}, {@code $2b$}, {@code $2y$}). 만들기:
 *     {@code docker run --rm caddy:2-alpine caddy hash-password}
 */
@Validated
@ConfigurationProperties("auth")
public record AuthProperties(
        @NotBlank(message = "로그인 아이디(auth.username, 환경변수 AUTH_USERNAME)가 필요합니다")
        String username,
        @NotBlank(message = "비밀번호 해시(auth.password-hash, 환경변수 AUTH_PASSWORDHASH)가 필요합니다")
        String passwordHash) {

    /** bcrypt 해시: $2a$/$2b$/$2y$, 비용 두 자리(4~31은 BCryptPasswordEncoder가 확인), 솔트+해시 53자. */
    private static final Pattern BCRYPT_HASH = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    /** 해시가 bcrypt 형식이 아니면 시작을 멈춘다. 메시지에 값을 넣지 않는다(비밀번호를 잘못 넣었을 수 있음). */
    public void requireBcryptHash() {
        if (!BCRYPT_HASH.matcher(passwordHash).matches()) {
            throw new IllegalStateException("auth.password-hash(환경변수 AUTH_PASSWORDHASH)가 bcrypt 해시 형식($2a$...)이 아님."
                    + " 비밀번호 자체가 아니라 'docker run --rm -it caddy:2-alpine caddy hash-password'로 만든 해시를 넣고,"
                    + " deploy/.env에서는 작은따옴표로 감쌀 것 (감싸지 않으면 compose가 $ 뒤를 변수로 읽어 해시가 깨짐)");
        }
    }

    /** 로그나 예외 메시지에 해시가 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "AuthProperties[username=" + username + ", passwordHash=(숨김)]";
    }
}
