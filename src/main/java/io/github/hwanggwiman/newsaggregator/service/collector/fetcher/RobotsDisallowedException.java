package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

/**
 * robots.txt 때문에 수집하지 않은 경우. 소스 실패로 기록되어(last_error) 백오프 뒤 다시 확인한다.
 * 소스를 끄지 않으므로 사이트가 robots.txt를 바꾸면 저절로 수집이 재개된다.
 */
public class RobotsDisallowedException extends RuntimeException {

    public RobotsDisallowedException(String message) {
        super(message);
    }

    public RobotsDisallowedException(String message, Throwable cause) {
        super(message, cause);
    }
}
