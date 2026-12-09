package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 테스트용 피드 파일은 src/test/resources/feeds/ 에 있다. (실제 기사가 아닌 가짜 내용) */
class RssAdapterTest {

    private static final Source SOURCE = new Source("피드", SourceType.RSS, "https://example.com/rss", Instant.now());

    private final RssAdapter adapter = new RssAdapter();

    private List<RawArticle> adapt(String file, String contentType) {
        return adapter.adapt(SOURCE, new FetchResult(TestHttpServer.readResource("/feeds/" + file), contentType));
    }

    @Test
    void supportsRssType() {
        assertThat(adapter.supportedType()).isEqualTo(SourceType.RSS);
    }

    @Test
    void readsRss2() {
        List<RawArticle> articles = adapt("rss2.xml", "application/rss+xml; charset=UTF-8");

        assertThat(articles).hasSize(3);
        // 값은 정리하지 않고 그대로 꺼낸다. (HTML 제거, URL 정규화는 Normalizer의 일)
        assertThat(articles.get(0)).isEqualTo(new RawArticle(
                "첫 번째 기사",
                "https://news.example.com/articles/1?utm_source=rss",
                "<p>첫 번째 <b>요약</b></p>",
                "홍길동 기자",
                Instant.parse("2026-12-01T00:30:00Z")));
    }

    @Test
    void rss2WithoutDescriptionUsesContentAndHasNoDate() {
        RawArticle article = adapt("rss2.xml", null).get(1);

        assertThat(article.summary()).isEqualTo("<p>본문만 있는 기사</p>");
        assertThat(article.publishedAt()).isNull();
    }

    @Test
    void rss2WithoutLinkHasNullUrl() {
        // 링크가 없는 기사도 그대로 넘기고, 저장 여부는 Normalizer가 판단한다.
        assertThat(adapt("rss2.xml", null).get(2).url()).isNull();
    }

    @Test
    void readsAtom() {
        List<RawArticle> articles = adapt("atom.xml", "application/atom+xml");

        assertThat(articles).hasSize(2);
        assertThat(articles.get(0)).isEqualTo(new RawArticle(
                "Atom 기사",
                "https://atom.example.com/posts/1",
                "Atom 요약",
                "김기자",
                Instant.parse("2026-12-01T00:00:00Z")));
    }

    @Test
    void atomWithoutPublishedUsesUpdatedAndContent() {
        RawArticle article = adapt("atom.xml", null).get(1);

        assertThat(article.publishedAt()).isEqualTo(Instant.parse("2026-12-01T11:00:00Z"));
        assertThat(article.summary()).isEqualTo("<p>Atom 본문</p>");
        assertThat(article.url()).isEqualTo("https://atom.example.com/posts/2");
    }

    @Test
    void readsEucKrFeedUsingXmlDeclaration() {
        // Content-Type에 charset이 없어도 XML 선언(encoding="EUC-KR")을 보고 한글을 올바르게 읽는다.
        List<RawArticle> articles = adapt("euc-kr.xml", "text/xml");

        assertThat(articles).singleElement().satisfies(article -> {
            assertThat(article.title()).isEqualTo("한글 인코딩 기사");
            assertThat(article.summary()).isEqualTo("본문도 한글입니다");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"broken.xml", "not-a-feed.html"})
    void unreadableDocumentFails(String file) {
        assertThatThrownBy(() -> adapt(file, null)).isInstanceOf(AdapterException.class);
    }

    @Test
    void doctypeIsRejectedToPreventXxe() {
        // xxe.xml: 외부 엔티티로 서버 파일(/etc/hostname)을 읽으려는 피드. ROME이 DOCTYPE 선언 자체를 거부한다.
        assertThatThrownBy(() -> adapt("xxe.xml", null))
                .isInstanceOf(AdapterException.class)
                .hasMessageContaining("DOCTYPE is disallowed");
    }

    @Test
    void emptyBodyFails() {
        assertThatThrownBy(() -> adapter.adapt(SOURCE, new FetchResult(new byte[0], null)))
                .isInstanceOf(AdapterException.class);
    }
}
