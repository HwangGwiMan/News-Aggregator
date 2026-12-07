package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

/**
 * 기사 정리 규칙:
 * <ol>
 *   <li>url: 원본은 앞뒤 공백만 제거, 정규화 URL과 중복 판별 키 생성</li>
 *   <li>title: HTML 태그 제거, 문자 엔티티 변환, 공백 정리. 비어 있으면 저장하지 않음</li>
 *   <li>summary: title과 같은 정리. 비어 있으면 null. 길이는 자르지 않음(화면에서 조절)</li>
 *   <li>author: 공백 정리, 비어 있으면 null, 200자(DB varchar(200))를 넘으면 자름</li>
 *   <li>publishedAt: 현재보다 10분 넘게 미래면 null (시간대를 잘못 적은 피드 대응)</li>
 * </ol>
 */
@Component
public class DefaultArticleNormalizer implements ArticleNormalizer {

    static final int AUTHOR_MAX_LENGTH = 200;
    static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(10);

    /** 일반 공백 문자와 &nbsp;(U+00A0)를 모두 공백으로 본다. Java의 \s는 U+00A0을 포함하지 않는다. */
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00A0]+");

    private final UrlNormalizer urlNormalizer;
    private final DedupKeyGenerator dedupKeyGenerator;
    private final Clock clock;

    public DefaultArticleNormalizer(UrlNormalizer urlNormalizer, DedupKeyGenerator dedupKeyGenerator, Clock clock) {
        this.urlNormalizer = urlNormalizer;
        this.dedupKeyGenerator = dedupKeyGenerator;
        this.clock = clock;
    }

    @Override
    public NormalizedArticle normalize(RawArticle article) {
        String url = article.url() == null ? null : article.url().strip();

        String canonicalUrl;
        try {
            canonicalUrl = urlNormalizer.normalize(url);
        } catch (InvalidUrlException e) {
            throw new InvalidArticleException(url, "URL 오류 (" + e.getReason() + ")", e);
        }

        String title = cleanText(article.title());
        if (title == null) {
            throw new InvalidArticleException(url, "제목 없음");
        }

        return new NormalizedArticle(
                title,
                url,
                canonicalUrl,
                dedupKeyGenerator.generate(canonicalUrl),
                cleanText(article.summary()),
                truncate(collapseWhitespace(article.author()), AUTHOR_MAX_LENGTH),
                trustedPublishedAt(article.publishedAt()));
    }

    /** HTML 태그 제거 + 문자 엔티티(&amp; 등) 변환 + 공백 정리. 결과가 비면 null. */
    private String cleanText(String html) {
        if (html == null) {
            return null;
        }
        // text()는 태그를 지우고 엔티티를 변환한다. <script> 내용은 텍스트가 아니라서 포함되지 않는다.
        return collapseWhitespace(Jsoup.parseBodyFragment(html).text());
    }

    /** 연속 공백/줄바꿈을 공백 하나로, 앞뒤 공백 제거. 결과가 비면 null. */
    private String collapseWhitespace(String text) {
        if (text == null) {
            return null;
        }
        String collapsed = WHITESPACE.matcher(text).replaceAll(" ").strip();
        return collapsed.isEmpty() ? null : collapsed;
    }

    /**
     * 문자 수(code point) 기준으로 자른다. PostgreSQL varchar(n)도 문자 수 기준이다.
     * String.length()는 이모지처럼 2개의 char로 표현되는 문자를 2로 세므로 쓰지 않는다.
     */
    private String truncate(String text, int maxLength) {
        if (text == null || text.codePointCount(0, text.length()) <= maxLength) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxLength));
    }

    private Instant trustedPublishedAt(Instant publishedAt) {
        if (publishedAt == null) {
            return null;
        }
        Instant limit = clock.instant().plus(FUTURE_TOLERANCE);
        return publishedAt.isAfter(limit) ? null : publishedAt;
    }
}
