package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

/**
 * robots.txt 때문에 수집하지 않은 경우. 소스 실패로 기록되어(last_error) 백오프 뒤 다시 확인한다.
 * 소스를 끄지 않으므로 사이트가 robots.txt를 바꾸면 저절로 수집이 재개된다.
 *
 * <p>이유는 두 가지다. 수집기에게는 둘 다 "전부 금지"(RFC 9309)라 같은 예외로 다루고, 미리보기 API처럼 사용자에게
 * 이유를 알려 줘야 하는 곳만 isUnavailable()로 나눈다.
 * <ul>
 *   <li>robots.txt의 규칙이 금지함 → 사용자가 다른 페이지를 골라야 한다</li>
 *   <li>robots.txt를 가져올 수 없음(429·5xx·연결 실패·타임아웃) → 상대 서버 문제라 나중에 다시 될 수 있다</li>
 * </ul>
 */
public class RobotsDisallowedException extends RuntimeException {

    private final boolean unavailable;

    /** robots.txt의 규칙이 금지함 (또는 robots.txt 주소를 만들 수 없는 URL). */
    public RobotsDisallowedException(String message) {
        this(message, null, false);
    }

    public RobotsDisallowedException(String message, Throwable cause) {
        this(message, cause, false);
    }

    private RobotsDisallowedException(String message, Throwable cause, boolean unavailable) {
        super(message, cause);
        this.unavailable = unavailable;
    }

    /** robots.txt를 가져올 수 없어서 명세대로 전부 금지로 본 경우. */
    public static RobotsDisallowedException unavailable(String message, Throwable cause) {
        return new RobotsDisallowedException(message, cause, true);
    }

    public static RobotsDisallowedException unavailable(String message) {
        return unavailable(message, null);
    }

    /**
     * robots.txt를 가져올 수 없어서인지 (규칙이 금지한 것이 아니라).
     * 내부 주소라 막혀서 가져오지 못한 경우도 true다. 그 경우를 따로 보려면 isBlockedAddress()를 함께 본다.
     */
    public boolean isUnavailable() {
        return unavailable;
    }

    /** robots.txt 요청이 내부 주소라 막혔는지 (robots.txt로 가는 리다이렉트가 막힌 경우 포함). */
    public boolean isBlockedAddress() {
        return BlockedAddressException.isCauseOf(this);
    }
}
