package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 정규화 URL로 중복 판별 키(item.dedup_key)를 만든다.
 * SHA-256 해시를 소문자 16진수 64자로 표현한다. URL 길이와 관계없이 항상 64자라 unique 인덱스에 안전하다.
 */
@Component
public class DedupKeyGenerator {

    public String generate(String canonicalUrl) {
        Objects.requireNonNull(canonicalUrl, "canonicalUrl");
        // MessageDigest는 스레드 안전하지 않으므로 필드에 두지 않고 호출마다 새로 만든다.
        byte[] hash = sha256().digest(canonicalUrl.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // 모든 Java 구현체는 SHA-256을 반드시 제공하므로 일어나지 않는다.
            throw new IllegalStateException(e);
        }
    }
}
