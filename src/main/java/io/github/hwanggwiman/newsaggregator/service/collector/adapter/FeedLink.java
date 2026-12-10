package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

/**
 * 피드 찾기로 찾은 피드 후보 하나.
 *
 * @param url    등록할 때와 같은 형태로 정리한 피드 주소 (앞뒤 공백 제거, 한글 도메인은 punycode, http/https 절대 주소)
 * @param title  사이트가 알려 준 제목. 공백을 정리하고 소스 이름 길이로 자름. 없으면 null
 * @param format 피드 형식
 */
public record FeedLink(String url, String title, FeedFormat format) {
}
