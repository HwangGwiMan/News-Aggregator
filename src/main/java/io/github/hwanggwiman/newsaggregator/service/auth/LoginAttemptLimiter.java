package io.github.hwanggwiman.newsaggregator.service.auth;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 로그인 시도 제한: 같은 곳(IP)에서 {@code window} 안에 {@code maxAttempts}번 실패하면 남은 시간 동안 로그인을 받지 않는다.
 * 비밀번호를 하나씩 넣어 보는 공격(무차별 대입)을 느리게 만든다.
 *
 * <ul>
 *   <li><b>시도하기 전에 센다</b>({@link #tryAcquire}): 확인한 뒤 실패를 세면, bcrypt 비교(약 0.1초) 동안 동시에 보낸 요청이
 *       모두 확인을 통과한다. 성공하면 기록을 지운다({@link #reset}) → 결과적으로 "실패 횟수"
 *   <li>창은 첫 시도부터 고정 길이: 막힌 동안 더 보내도 늘어나지 않는다. 주인이 막혔을 때 기다릴 시간을 알 수 있게
 *   <li>IPv6는 /64 단위로 센다: 한 가입자가 보통 /64 전체를 받아 주소를 얼마든지 바꿀 수 있기 때문
 *   <li>메모리: 기록은 {@code maxTracked}개까지. 가득 차면 끝난 기록을 치우고, 그래도 가득이면 새 곳은 세지 않고
 *       통과시킨다(fail-open). 반대로 막으면 주소를 많이 가진 공격자가 표를 채워 주인의 로그인을 막을 수 있다.
 *       표를 채울 만큼 주소를 가진 공격자에게는 이 제한이 약하다는 한계는 받아들인다 (CLAUDE.md "API 인증")
 *   <li>재시작하면 비운다. 저장할 가치가 없는 짧은 기록이라 DB에 두지 않는다
 * </ul>
 */
public class LoginAttemptLimiter {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptLimiter.class);

    private final Clock clock;
    private final int maxAttempts;
    private final Duration window;
    private final int maxTracked;
    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();

    public LoginAttemptLimiter(Clock clock, int maxAttempts, Duration window, int maxTracked) {
        if (maxAttempts < 1 || window.isNegative() || window.isZero() || maxTracked < 1) {
            throw new IllegalArgumentException("시도 제한 설정이 올바르지 않음");
        }
        this.clock = clock;
        this.maxAttempts = maxAttempts;
        this.window = window;
        this.maxTracked = maxTracked;
    }

    /**
     * 시도 한 번을 센다. 이미 다 썼으면 세지 않고 다시 시도할 수 있을 때까지 남은 시간을 돌려준다.
     *
     * @return 막혔으면 남은 시간, 시도해도 되면 빈 값
     */
    public Optional<Duration> tryAcquire(String clientAddress) {
        String key = keyOf(clientAddress);
        Instant now = clock.instant();
        if (!attempts.containsKey(key) && attempts.size() >= maxTracked) {
            attempts.values().removeIf(a -> a.isOver(now, window));
            if (attempts.size() >= maxTracked) {
                log.warn("로그인 시도 기록이 가득 차서({}개) 새 주소의 시도를 세지 않음", maxTracked);
                return Optional.empty();
            }
        }
        Duration[] blocked = new Duration[1];
        attempts.compute(key, (k, current) -> {
            if (current == null || current.isOver(now, window)) {
                return new Attempts(now, 1);
            }
            if (current.count() >= maxAttempts) {
                blocked[0] = Duration.between(now, current.windowStart().plus(window));
                return current;
            }
            return new Attempts(current.windowStart(), current.count() + 1);
        });
        return Optional.ofNullable(blocked[0]);
    }

    /** 로그인에 성공하면 그곳의 기록을 지운다. */
    public void reset(String clientAddress) {
        attempts.remove(keyOf(clientAddress));
    }

    /** IPv4는 주소 그대로, IPv6는 앞 64비트. 주소로 읽히지 않는 값(있을 수 없지만)은 그대로 쓴다. */
    static String keyOf(String clientAddress) {
        if (clientAddress == null || !clientAddress.contains(":")) {
            return String.valueOf(clientAddress);
        }
        try {
            // 콜론이 있는 IP 리터럴이라 DNS를 조회하지 않는다
            byte[] bytes = InetAddress.getByName(clientAddress).getAddress();
            if (bytes.length != 16) {
                return clientAddress;
            }
            StringBuilder prefix = new StringBuilder();
            for (int i = 0; i < 8; i += 2) {
                prefix.append(Integer.toHexString(((bytes[i] & 0xff) << 8) | (bytes[i + 1] & 0xff))).append(':');
            }
            return prefix.append(":/64").toString();
        } catch (UnknownHostException e) {
            return clientAddress;
        }
    }

    private record Attempts(Instant windowStart, int count) {

        boolean isOver(Instant now, Duration window) {
            return !now.isBefore(windowStart.plus(window));
        }
    }
}
