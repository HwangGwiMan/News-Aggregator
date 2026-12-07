package io.github.hwanggwiman.newsaggregator.service.collector;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewRequest;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewResponse;
import io.github.hwanggwiman.newsaggregator.dto.HtmlSelectorsDto;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.HtmlAdapter;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchOutcome;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsPolicy;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DedupKeyGenerator;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.DefaultArticleNormalizer;
import io.github.hwanggwiman.newsaggregator.service.collector.normalizer.UrlNormalizer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 테스트 서버(127.0.0.1)로는 확인할 수 없는 요청 주소 처리를 가짜 Fetcher로 확인한다.
 * 흐름 전체와 상태 코드는 HtmlPreviewIntegrationTest가 본다.
 */
class HtmlPreviewServiceTest {

    private final List<String> robotsChecked = new ArrayList<>();
    private final List<String> fetched = new ArrayList<>();
    private final List<CacheValidators> sentValidators = new ArrayList<>();

    private final HtmlPreviewService service = new HtmlPreviewService(
            new RobotsPolicy() {
                @Override
                public void check(String url) {
                    robotsChecked.add(url);
                }

                @Override
                public void checkRedirect(String redirectedUrl) {
                    robotsChecked.add("(redirect) " + redirectedUrl);
                }
            },
            (url, validators, redirectCheck) -> {
                fetched.add(url);
                sentValidators.add(validators);
                // 실제 Fetcher라면 리다이렉트를 따라가기 전에 부른다
                redirectCheck.check("https://moved.example/list");
                return new FetchOutcome.Modified(new FetchResult(
                        "<ul><li><a href=\"/news/1\">기사</a></li></ul>".getBytes(StandardCharsets.UTF_8),
                        "text/html; charset=UTF-8"));
            },
            new HtmlAdapter(),
            new DefaultArticleNormalizer(new UrlNormalizer(), new DedupKeyGenerator(), Clock.systemUTC()));

    @Test
    void requestsUrlInStoredFormLikeRegistration() {
        HtmlPreviewResponse response = service.preview(new HtmlPreviewRequest(" https://한글.kr/news/list ",
                new HtmlSelectorsDto("li", null, null, null, null, null)));

        // 등록과 같이 앞뒤 공백을 빼고 한글 도메인은 punycode로 (JDK HttpClient와 robots.txt 주소 계산은 ASCII 호스트만 다룬다)
        // 리다이렉트된 주소도 실제 수집과 같이 robots.txt로 확인한다 (메시지가 다른 checkRedirect)
        assertThat(robotsChecked).containsExactly("https://xn--bj0bj06e.kr/news/list",
                "(redirect) https://moved.example/list");
        assertThat(fetched).containsExactly("https://xn--bj0bj06e.kr/news/list");
        // 저장된 ETag 등이 없으므로 조건부 요청을 보내지 않는다
        assertThat(sentValidators).containsExactly(CacheValidators.NONE);
        // 받은 주소를 모르면(가짜 Fetcher) 리다이렉트 없음으로 본다
        assertThat(response.finalUrl()).isNull();
        // 상대 링크의 기준도 바꾼 주소
        assertThat(response.articles()).extracting(HtmlPreviewResponse.Article::url)
                .containsExactly("https://xn--bj0bj06e.kr/news/1");
    }
}
