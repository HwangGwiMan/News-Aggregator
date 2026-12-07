package io.github.hwanggwiman.newsaggregator.dto;

import java.time.Instant;
import java.util.List;

/**
 * HTML 선택자 미리보기 결과. 실제 수집과 같은 단계(Adapter → Normalizer)를 거친 "저장될 모습"이며, 저장은 하지 않는다.
 * 받은 HTML 원문과 정리 전 값은 돌려주지 않는다(이 API가 남의 페이지를 대신 읽어 주는 프록시가 되지 않게).
 *
 * @param finalUrl     리다이렉트됐으면 실제로 받은 페이지 주소, 아니면 null. 상대 링크는 이 주소 기준으로 풀린다.
 *                     화면은 null이 아니면 "이 주소는 finalUrl로 이동함"을 안내할 수 있다 (최종 주소로 등록할지는 사용자가 정함)
 * @param matchedCount 기사 선택자에 맞은 요소 수. 수집은 이 중 앞의 maxItems개만 한다
 * @param maxItems     한 페이지에서 수집하는 최대 기사 수 (HtmlAdapter.MAX_ITEMS)
 * @param articleCount 저장될 기사 수 (articles는 그중 앞의 일부)
 * @param articles     저장될 기사, 앞에서부터 최대 SAMPLE_SIZE개
 * @param skippedCount 건너뛸 기사 수 (skipped는 그중 앞의 일부)
 * @param skipped      건너뛸 기사와 이유, 앞에서부터 최대 SAMPLE_SIZE개
 */
public record HtmlPreviewResponse(
        String finalUrl,
        int matchedCount,
        int maxItems,
        int articleCount,
        List<Article> articles,
        int skippedCount,
        List<Skipped> skipped) {

    /** articles, skipped 각각 앞에서부터 이만큼만 보낸다. 선택자가 맞는지 보기에는 충분하고 응답이 커지지 않는다. */
    public static final int SAMPLE_SIZE = 20;

    public HtmlPreviewResponse {
        articles = List.copyOf(articles);
        skipped = List.copyOf(skipped);
    }

    /**
     * 저장될 기사 하나. 값은 Normalizer가 정리한 그대로다.
     *
     * @param position    선택자에 맞은 요소 중 몇 번째인지 (1부터)
     * @param publishedAt 발행 시각, 읽지 못했으면 null (저장되면 화면은 수집 시각으로 대신 보여 준다)
     */
    public record Article(int position, String title, String url, String summary, Instant publishedAt) {
    }

    /**
     * 건너뛸 기사 하나. 제목이 없어 건너뛰는 경우도 있으므로 페이지에서 찾을 수 있게 위치를 준다.
     *
     * @param position 선택자에 맞은 요소 중 몇 번째인지 (1부터)
     * @param url      꺼낸 링크, 없으면 null
     * @param reason   건너뛰는 이유 (예: "제목 없음", "URL 오류 (비어 있음)")
     */
    public record Skipped(int position, String url, String reason) {
    }
}
