package io.github.hwanggwiman.newsaggregator.repository;

/** 소스의 id와 URL만 읽을 때 쓰는 결과 (엔티티와 라벨을 읽지 않는다). */
public record SourceIdAndUrl(Long id, String url) {
}
