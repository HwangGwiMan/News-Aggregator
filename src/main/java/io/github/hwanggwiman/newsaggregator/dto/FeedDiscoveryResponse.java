package io.github.hwanggwiman.newsaggregator.dto;

import java.util.List;

/**
 * 피드 찾기 결과. 받은 HTML 원문은 돌려주지 않는다(이 API가 남의 페이지를 대신 읽어 주는 프록시가 되지 않게).
 *
 * @param finalUrl 리다이렉트됐으면 실제로 받은 주소, 아니면 null (선택자 미리보기와 같은 규칙). 상대 링크는 이 주소 기준
 * @param feeds    찾은 피드 후보, 페이지에 적힌 순서. 없으면 빈 목록(사이트가 피드를 알려 주지 않음)
 */
public record FeedDiscoveryResponse(String finalUrl, List<Feed> feeds) {

    public FeedDiscoveryResponse {
        feeds = List.copyOf(feeds);
    }

    /**
     * 피드 후보 하나. 등록 요청의 url에 그대로 넣을 수 있는 형태다(공백 제거, 한글 도메인은 punycode).
     *
     * @param url                피드 주소. 넣은 주소가 피드 자체면 넣은 주소(리다이렉트됐어도. 받은 주소는 finalUrl)
     * @param title              사이트가 알려 준 제목(소스 이름 최대 길이로 자름), 없으면 null
     * @param type               피드 형식 (둘 다 RSS 소스로 등록한다)
     * @param registeredSourceId 같은 URL로 이미 등록된 소스의 id, 없으면 null
     */
    public record Feed(String url, String title, FeedType type, Long registeredSourceId) {
    }

    public enum FeedType {
        RSS,
        ATOM
    }
}
