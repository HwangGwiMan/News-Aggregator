package io.github.hwanggwiman.newsaggregator.dto;

import java.util.List;

/**
 * OPML 가져오기 결과: 등록할 수 있는 피드 후보와 건너뛴 항목. 저장하지 않는다.
 * 화면은 사용자가 고른 후보마다 등록 API(POST /api/sources, type RSS)를 부른다.
 *
 * @param feeds   후보. 파일 순서, 같은 URL은 하나로 합침
 * @param skipped 피드 주소(xmlUrl)가 있지만 등록할 수 없는 항목. 파일 순서
 */
public record OpmlImportResponse(List<Feed> feeds, List<Skipped> skipped) {

    /**
     * @param url                등록과 같은 형태로 정리한 주소 (앞뒤 공백 제거, 한글 도메인 punycode)
     * @param name               이름 칸에 넣을 값 (title, 없으면 text를 다듬음). 없으면 null
     * @param labels             감싼 폴더와 category에서 꺼낸 라벨 (등록 규칙에 맞는 것만, 최대 10개)
     * @param registeredSourceId 같은 URL로 이미 등록된 소스의 id. 없으면 null
     */
    public record Feed(String url, String name, List<String> labels, Long registeredSourceId) {
    }

    /**
     * @param title  다듬은 이름 (없으면 null)
     * @param xmlUrl 파일에 적힌 피드 주소 (앞뒤 공백만 지움)
     * @param reason 건너뛴 이유
     */
    public record Skipped(String title, String xmlUrl, String reason) {
    }
}
