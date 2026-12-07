package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * UrlNormalizer와 DedupKeyGenerator는 외부 의존이 없는 순수 계산이라 mock 대신 실제 객체를 쓴다.
 * 현재 시각은 Clock.fixed로 고정해서 실행 시점과 관계없이 결과가 같게 한다.
 */
class DefaultArticleNormalizerTest {

    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");
    private static final String URL = "https://example.com/news/1";

    private final DedupKeyGenerator dedupKeyGenerator = new DedupKeyGenerator();
    private final DefaultArticleNormalizer normalizer = new DefaultArticleNormalizer(
            new UrlNormalizer(), dedupKeyGenerator, Clock.fixed(NOW, ZoneOffset.UTC));

    private NormalizedArticle normalize(String title, String url, String summary, String author, Instant publishedAt) {
        return normalizer.normalize(new RawArticle(title, url, summary, author, publishedAt));
    }

    @Test
    void mapsAllFields() {
        Instant publishedAt = NOW.minusSeconds(3600);

        NormalizedArticle result = normalize(
                "제목", "  http://www.example.com/news/1?utm_source=rss  ", "요약", "홍길동 기자", publishedAt);

        assertThat(result.title()).isEqualTo("제목");
        assertThat(result.url()).isEqualTo("http://www.example.com/news/1?utm_source=rss");
        assertThat(result.canonicalUrl()).isEqualTo(URL);
        assertThat(result.dedupKey()).isEqualTo(dedupKeyGenerator.generate(URL));
        assertThat(result.summary()).isEqualTo("요약");
        assertThat(result.author()).isEqualTo("홍길동 기자");
        assertThat(result.publishedAt()).isEqualTo(publishedAt);
    }

    @Nested
    class Url {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "not a url", "ftp://example.com/a"})
        void invalidUrlIsRejectedWithCause(String url) {
            assertThatThrownBy(() -> normalize("제목", url, null, null, null))
                    .isInstanceOf(InvalidArticleException.class)
                    .hasCauseInstanceOf(InvalidUrlException.class);
        }

        @Test
        void reasonIncludesUrlErrorWithoutUrl() {
            assertThatThrownBy(() -> normalize("제목", "ftp://example.com/a", null, null, null))
                    .isInstanceOfSatisfying(InvalidArticleException.class, e -> {
                        // 미리보기 응답은 URL을 따로 보여 주므로, 이유에는 URL이 들어가지 않는다.
                        assertThat(e.getReason()).isEqualTo("URL 오류 (http/https가 아님)");
                        assertThat(e.getUrl()).isEqualTo("ftp://example.com/a");
                    });
        }
    }

    @Nested
    class Title {

        @ParameterizedTest(name = "[{index}] {0}")
        @CsvSource(delimiterString = " | ", textBlock = """
                '<b>속보</b> 금리 &amp; 환율'           | 속보 금리 & 환율
                '  첫째 줄\n\t 둘째 줄  '               | 첫째 줄 둘째 줄
                '제목&nbsp;&nbsp;테스트'                | 제목 테스트
                '<a href="https://x.com">링크</a> 제목' | 링크 제목
                'a < b 비교'                           | a < b 비교
                """)
        void removesHtmlAndCollapsesWhitespace(String title, String expected) {
            String unescaped = title.replace("\\n", "\n").replace("\\t", "\t");

            assertThat(normalize(unescaped, URL, null, null, null).title()).isEqualTo(expected);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "<br/>", "<p> &nbsp; </p>"})
        void emptyTitleIsRejected(String title) {
            assertThatThrownBy(() -> normalize(title, URL, null, null, null))
                    .isInstanceOf(InvalidArticleException.class)
                    .hasMessageContaining("제목 없음")
                    .extracting("reason").isEqualTo("제목 없음");
        }
    }

    @Nested
    class Summary {

        @Test
        void removesHtmlIncludingScriptContent() {
            String summary = "<p>요약 <script>alert('x')</script>입니다</p><img src=\"a.jpg\">";

            assertThat(normalize("제목", URL, summary, null, null).summary()).isEqualTo("요약 입니다");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "<p></p>", "<img src=\"a.jpg\">"})
        void emptySummaryBecomesNull(String summary) {
            assertThat(normalize("제목", URL, summary, null, null).summary()).isNull();
        }

        @Test
        void longSummaryIsNotTruncated() {
            String summary = "가".repeat(5000);

            assertThat(normalize("제목", URL, summary, null, null).summary()).hasSize(5000);
        }
    }

    @Nested
    class Author {

        @Test
        void collapsesWhitespace() {
            assertThat(normalize("제목", URL, null, "  홍길동\n 기자  ", null).author()).isEqualTo("홍길동 기자");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\n\t"})
        void emptyAuthorBecomesNull(String author) {
            assertThat(normalize("제목", URL, null, author, null).author()).isNull();
        }

        @Test
        void authorOver200CharsIsTruncated() {
            String author = "가".repeat(250);

            assertThat(normalize("제목", URL, null, author, null).author()).isEqualTo("가".repeat(200));
        }

        @Test
        void authorOf200CharsIsKept() {
            String author = "가".repeat(200);

            assertThat(normalize("제목", URL, null, author, null).author()).isEqualTo(author);
        }

        @Test
        void truncatesByCharacterNotByJavaChar() {
            // 이모지는 Java char 2개로 표현되지만 PostgreSQL은 1글자로 센다.
            String author = "😀".repeat(201);

            String result = normalize("제목", URL, null, author, null).author();

            assertThat(result.codePointCount(0, result.length())).isEqualTo(200);
            assertThat(result).isEqualTo("😀".repeat(200));
        }
    }

    @Nested
    class PublishedAt {

        @Test
        void pastIsKept() {
            Instant past = NOW.minusSeconds(86_400);

            assertThat(normalize("제목", URL, null, null, past).publishedAt()).isEqualTo(past);
        }

        @Test
        void upToTenMinutesInFutureIsKept() {
            Instant edge = NOW.plus(DefaultArticleNormalizer.FUTURE_TOLERANCE);

            assertThat(normalize("제목", URL, null, null, edge).publishedAt()).isEqualTo(edge);
        }

        @Test
        void moreThanTenMinutesInFutureBecomesNull() {
            Instant tooFar = NOW.plus(DefaultArticleNormalizer.FUTURE_TOLERANCE).plusSeconds(1);

            assertThat(normalize("제목", URL, null, null, tooFar).publishedAt()).isNull();
        }

        @Test
        void nullStaysNull() {
            assertThat(normalize("제목", URL, null, null, null).publishedAt()).isNull();
        }
    }
}
