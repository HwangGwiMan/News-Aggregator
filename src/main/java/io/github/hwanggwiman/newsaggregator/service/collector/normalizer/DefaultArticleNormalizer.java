package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

import io.github.hwanggwiman.newsaggregator.service.collector.model.NormalizedArticle;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

/**
 * 기사 정리 규칙:
 * <ol>
 *   <li>url: 원본은 앞뒤 공백만 제거, 정규화 URL과 중복 판별 키 생성.
 *       정규화 URL이 기사를 꺼낸 목록 페이지 자신(RawArticle.pageUrls)과 같으면 저장하지 않음</li>
 *   <li>title: HTML 태그 제거, 문자 엔티티 변환, 공백 정리. 비어 있으면 저장하지 않음.
 *       HTML을 한 번 더 이스케이프한 피드는 한 번 더 푼다(cleanText 참고)</li>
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

    /** 피드 본문에 흔히 쓰이는 HTML 태그. 이름 뒤에 다른 글자가 붙은 것(&lt;bold&gt;)은 맞지 않는다. */
    private static final String COMMON_TAGS = "p|br|span|div|a|img|b|strong|em|i|u|font|ul|ol|li|table|tbody|thead"
            + "|tr|td|th|h[1-6]|blockquote|hr|sup|sub|pre|code|figure|figcaption|section|article";

    /**
     * 한 번 푼 글이 "글자로 남은 HTML"인지 보는 표시: 흔한 태그의 닫는 태그(&lt;/p&gt;)이거나 속성이 있는 여는 태그
     * (&lt;p style="..."&gt;). 이중 이스케이프된 피드 본문에는 거의 언제나 이런 태그가 있다.
     * 속성 없는 여는 태그(&lt;div&gt;)만으로는 보지 않는다: "&lt;div&gt; 레이아웃"처럼 태그를 글자로 설명하는 제목을 지우지 않게.
     */
    private static final Pattern ESCAPED_MARKUP = Pattern.compile(
            "<(?:/(?:" + COMMON_TAGS + ")\\s*|(?:" + COMMON_TAGS + ")\\s+[a-z-]+\\s*=[^<>]*)>",
            Pattern.CASE_INSENSITIVE);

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
        if (pointsToListPage(canonicalUrl, article.pageUrls())) {
            throw new InvalidArticleException(url, "링크가 목록 페이지 자신을 가리킴");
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

    /**
     * 빈 href나 "#" 링크는 목록 페이지 자신으로 풀린다. 그대로 저장하면 그런 기사가 모두 목록 페이지 주소 하나로 합쳐져
     * (중복 판별이 전역) 처음 하나만 목록 페이지를 링크로 저장된다.
     * 문자열이 아니라 정규화한 URL끼리 비교한다: fragment, www., 끝 / 등은 중복 판별과 같은 기준으로 같은 페이지다.
     * 정규화할 수 없는 페이지 주소는 비교에서 뺀다(기사 링크는 이미 정규화됐으므로 그 주소와 같을 수 없다).
     */
    private boolean pointsToListPage(String canonicalUrl, List<String> pageUrls) {
        for (String pageUrl : pageUrls) {
            try {
                if (canonicalUrl.equals(urlNormalizer.normalize(pageUrl))) {
                    return true;
                }
            } catch (InvalidUrlException e) {
                // 비교할 수 없는 주소라 넘어간다
            }
        }
        return false;
    }

    /**
     * HTML 태그 제거 + 문자 엔티티(&amp; 등) 변환 + 공백 정리. 결과가 비면 null.
     *
     * <p>HTML을 한 번 더 이스케이프한 피드(CDATA 안의 {@code &lt;p&gt;}, 또는 {@code &amp;lt;p&amp;gt;})는 한 번 풀면
     * 태그가 글자로 남는다. 다음 두 조건을 모두 만족할 때만 한 번 더 푼다(최대 한 번).
     * <ol>
     *   <li>원문에 진짜 태그(요소)가 없다: 진짜 HTML을 쓴 피드에서 {@code &lt;div&gt;}처럼 이스케이프한 글자는
     *       태그를 설명하는 글이므로 그대로 둔다</li>
     *   <li>한 번 푼 글에 HTML 태그 모양이 있다(ESCAPED_MARKUP)</li>
     * </ol>
     * 진짜 태그 없이 글자만 이스케이프한 글이 마침 "&lt;/p&gt;"나 속성 있는 태그를 설명하면 그 글자가 지워진다(받아들인 한계).
     */
    private String cleanText(String html) {
        if (html == null) {
            return null;
        }
        // text()는 태그를 지우고 엔티티를 변환한다. <script> 내용은 텍스트가 아니라서 포함되지 않는다.
        Document parsed = Jsoup.parseBodyFragment(html);
        String text = parsed.text();
        if (parsed.body().childrenSize() == 0 && ESCAPED_MARKUP.matcher(text).find()) {
            text = Jsoup.parseBodyFragment(text).text();
        }
        return collapseWhitespace(text);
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
