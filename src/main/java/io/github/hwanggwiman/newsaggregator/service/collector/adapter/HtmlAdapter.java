package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * RSS가 없는 사이트의 목록 페이지에서 소스별 CSS 선택자(HtmlSelectors)로 기사를 꺼낸다.
 *
 * <p>RssAdapter처럼 값은 정리하지 않는다. 제목과 요약은 요소의 내부 HTML을 그대로 넘기고,
 * 태그 제거와 문자 엔티티 변환은 Normalizer가 한다(RSS의 description과 같은 경로).
 * 받은 HTML만 보므로 JavaScript로 그리는 페이지는 수집할 수 없다.
 */
@Component
public class HtmlAdapter implements SourceAdapter {

    private static final Logger log = LoggerFactory.getLogger(HtmlAdapter.class);

    /** 한 페이지에서 꺼내는 최대 기사 수. 선택자를 잘못 써서 페이지 전체를 긁는 경우를 막는다. */
    public static final int MAX_ITEMS = 200;

    @Override
    public SourceType supportedType() {
        return SourceType.HTML;
    }

    @Override
    public List<RawArticle> adapt(Source source, FetchResult fetched) {
        HtmlSelectors selectors = source.getHtmlSelectors();
        if (selectors == null) {
            // 엔티티와 DB 제약조건이 막으므로 일어나지 않아야 한다.
            throw new IllegalStateException("HTML 소스에 선택자 설정이 없음: id=" + source.getId());
        }
        // 리다이렉트됐으면 실제로 받은 페이지 주소가 상대 링크의 기준이다 (브라우저와 같음).
        HtmlExtraction extraction = extract(fetched.baseUrl(source.getUrl()), selectors, fetched);
        if (extraction.matchedCount() > MAX_ITEMS) {
            log.warn("기사 요소가 너무 많아 앞의 {}개만 씀 (소스 id={}, 찾은 수={}, 선택자={})",
                    MAX_ITEMS, source.getId(), extraction.matchedCount(), selectors.itemSelector());
        }
        return extraction.articles();
    }

    /**
     * 저장된 소스 없이 URL과 선택자만으로 기사를 꺼낸다. 선택자 미리보기(HtmlPreviewService)가 쓰고, adapt도 이것을 부른다.
     * 미리보기에는 저장된 Source가 없으므로, 엔티티를 임시로 만들지 않도록 필요한 값만 받는다.
     *
     * @param baseUrl 상대 링크의 기준 URL: 본문을 실제로 받은 주소({@link FetchResult#baseUrl}). 문서에 base href가 있으면 그것이 우선
     * @throws AdapterException HTML을 읽을 수 없거나 기사 선택자에 맞는 요소가 없을 때
     */
    public HtmlExtraction extract(String baseUrl, HtmlSelectors selectors, FetchResult fetched) {
        Document document = parseDocument(fetched, baseUrl);

        Elements items = document.select(selectors.itemSelector());
        if (items.isEmpty()) {
            // 빈 목록을 성공으로 두면 사이트 구조가 바뀌어도 아무도 모른다. 실패로 기록해 last_error에 남긴다.
            throw new AdapterException("기사 선택자에 맞는 요소가 없음 (" + selectors.itemSelector()
                    + "). 선택자가 맞는지, 사이트 구조가 바뀌었는지 확인하세요");
        }
        ZoneId zone = selectors.zone();
        List<String> pageUrls = pageUrls(baseUrl, document);
        List<RawArticle> articles = items.stream()
                .limit(MAX_ITEMS)
                .map(item -> toRawArticle(item, selectors, zone, pageUrls))
                .toList();
        return new HtmlExtraction(items.size(), articles);
    }

    /**
     * 인코딩: HTTP Content-Type의 charset → 없으면 jsoup이 BOM과 meta charset을 보고 판단한다(HTML 명세의 우선순위).
     * 기준 URL: 받은 페이지 주소. 문서에 base href가 있으면 jsoup이 그것으로 바꾼다(상대 base href는 받은 주소 기준).
     * 상대 링크는 이 기준으로 절대 URL이 된다. 피드 찾기(FeedLinkExtractor)도 같은 규칙으로 읽는다.
     */
    static Document parseDocument(FetchResult fetched, String baseUri) {
        try (InputStream in = new ByteArrayInputStream(fetched.body())) {
            return Jsoup.parse(in, charset(fetched.contentType()), baseUri);
        } catch (IOException e) {
            throw new AdapterException("HTML을 읽을 수 없음: " + e.getMessage(), e);
        }
    }

    /** Content-Type의 charset 이름. 없거나, 헤더가 깨졌거나, JVM이 모르는 charset이면 null(= jsoup이 판단). */
    static String charset(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return null;
        }
        try {
            Charset charset = MediaType.parseMediaType(contentType).getCharset();
            return charset == null ? null : charset.name();
        } catch (IllegalArgumentException e) {
            // InvalidMediaTypeException, UnsupportedCharsetException 모두 IllegalArgumentException이다.
            return null;
        }
    }

    /**
     * 기사 링크가 가리키면 안 되는 페이지 자신의 주소: 본문을 받은 주소와, 문서에 base href가 있으면 그 주소.
     * jsoup은 브라우저처럼 빈 href와 "#"만 있는 href를 base 주소(base href가 없으면 받은 주소)로 푼다.
     * 자바스크립트로 여는 링크(href="#" onclick=...)를 쓰는 사이트에서는 그런 기사가 모두 목록 페이지 주소 하나로 합쳐지므로,
     * Normalizer가 이 주소들과 같은 링크는 기사가 아닌 것으로 건너뛴다.
     */
    private static List<String> pageUrls(String baseUrl, Document document) {
        // base href가 있으면 jsoup이 문서의 baseUri를 그 절대 주소로 바꾼다. 없으면 받은 주소 그대로다.
        return Stream.of(baseUrl, document.baseUri())
                .filter(url -> url != null && !url.isBlank())
                .distinct()
                .toList();
    }

    private RawArticle toRawArticle(Element item, HtmlSelectors selectors, ZoneId zone, List<String> pageUrls) {
        // select/selectFirst는 요소 자신도 검사한다. 그래서 기사 요소가 곧 a 태그인 페이지도 기본값으로 된다.
        Element link = item.selectFirst(selectors.linkSelector() != null ? selectors.linkSelector() : "a[href]");
        Element title = selectors.titleSelector() != null ? item.selectFirst(selectors.titleSelector()) : link;
        Element summary = selectors.summarySelector() != null ? item.selectFirst(selectors.summarySelector()) : null;
        Element published = selectors.publishedAtSelector() != null
                ? item.selectFirst(selectors.publishedAtSelector()) : null;

        return new RawArticle(
                innerHtml(title),
                url(link),
                innerHtml(summary),
                null,
                publishedAt(published, zone),
                pageUrls);
    }

    /** 절대 URL로 바꾼 href. 링크가 없거나 바꿀 수 없으면 null → Normalizer가 그 기사만 건너뛴다. */
    private static String url(Element link) {
        if (link == null) {
            return null;
        }
        String url = link.absUrl("href");
        return url.isEmpty() ? null : url;
    }

    private static String innerHtml(Element element) {
        return element == null ? null : element.html();
    }

    /** 기계가 읽을 수 있는 값을 먼저 본다: time의 datetime → meta 등의 content → 요소의 글자. */
    private static Instant publishedAt(Element element, ZoneId zone) {
        if (element == null) {
            return null;
        }
        String value = element.hasAttr("datetime") ? element.attr("datetime")
                : element.hasAttr("content") ? element.attr("content")
                : element.text();
        return HtmlDateTimeParser.parse(value, zone);
    }
}
