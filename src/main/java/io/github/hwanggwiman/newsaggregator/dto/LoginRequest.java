package io.github.hwanggwiman.newsaggregator.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 로그인 요청. 저장하지도 쿼리에 쓰지도 않고 설정값과 비교만 하므로 제어 문자 검사는 두지 않는다.
 * 길이 제한은 큰 본문을 bcrypt에 넘기지 않기 위한 것이다 (bcrypt는 어차피 앞 72바이트까지만 받는다).
 */
public record LoginRequest(
        @NotBlank(message = "아이디를 입력하세요") @Size(max = 200, message = "아이디가 너무 깁니다") String username,
        @NotBlank(message = "비밀번호를 입력하세요") @Size(max = 200, message = "비밀번호가 너무 깁니다") String password) {

    /** 로그나 예외 메시지에 비밀번호가 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=(숨김)]";
    }
}
