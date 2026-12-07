package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import java.io.IOException;

/**
 * 내부망 등 수집기가 요청하면 안 되는 주소라서 요청하지 않았을 때 던진다.
 *
 * <p>IOException을 상속하는 이유: RestClient 인터셉터에서 던진 IOException은 연결 실패처럼
 * {@code ResourceAccessException}으로 감싸지므로, Fetcher와 robots.txt 확인이 이미 가진 실패 처리를 그대로 탄다.
 */
public class BlockedAddressException extends IOException {

    public BlockedAddressException(String message) {
        super(message);
    }
}
