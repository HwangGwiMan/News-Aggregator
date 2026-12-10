package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import com.rometools.rome.feed.synd.SyndFeed;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * 받은 본문에서 피드 후보를 찾는다 (피드 찾기, FeedDiscoveryService). HTTP와 DB를 모르는 순수한 단계다.
 *
 * <ol>
 *   <li>본문이 피드 자체면(ROME으로 읽힘) 넣은 주소 하나가 후보다. 피드를 text/html·text/plain으로 내보내는 서버가 흔해서
 *       Content-Type보다 먼저 읽어 본다. HTML은 대부분 DOCTYPE에서 ROME이 바로 거부하므로 비용이 거의 없다</li>
 *   <li>HTML이면 {@code <link rel="alternate" type="application/rss+xml|application/atom+xml">}를 고른다.
 *       상대 href는 HtmlAdapter와 같은 기준(받은 주소, base href가 있으면 그것)으로 푼다</li>
 *   <li>둘 다 아니면(이미지, JSON 등) AdapterException: 사용자가 다른 주소를 넣어야 한다</li>
 * </ol>
 *
 * <p>후보 주소는 등록할 때와 같은 형태로 정리한다(앞뒤 공백 제거, 한글 도메인 punycode, http/https만). 그래야 "이미 등록됨"
 * 비교와 화면에서 등록할 때의 중복 검사가 같은 문자열로 된다. 같은 주소는 하나로 합치고 문서 순서를 지킨다.
 */
@Component
public class FeedLinkExtractor {

    /** 돌려주는 최대 후보 수. 링크를 수백 개 늘어놓은 페이지라도 응답이 커지지 않게. */
    public static final int MAX_FEEDS = 20;

    /** 제어 문자와 유니코드 공백(전각 공백, &nbsp; 포함)을 공백 하나로. */
    private static final Pattern SPACES = Pattern.compile("[\\p{Cc}\\p{Z}\\s]+");

    /**
     * @param requestedUrl 사용자가 넣은 주소(등록과 같은 형태로 정리한 값). 본문이 피드 자체면 이 주소가 후보다
     * @param fetched      받은 응답. 상대 링크의 기준은 받은 주소({@link FetchResult#baseUrl})
     * @throws AdapterException 피드도 HTML도 아니거나, 피드처럼 보이지만(Content-Type에 xml) 읽을 수 없을 때
     */
    public List<FeedLink> extract(String requestedUrl, FetchResult fetched) {
        AdapterException feedError;
        try {
            SyndFeed feed = RssAdapter.parseFeed(fetched);
            return normalizeUrl(requestedUrl)
                    .map(url -> List.of(new FeedLink(url, title(feedTitle(feed)),
                            FeedFormat.fromRomeFeedType(feed.getFeedType()))))
                    .orElse(List.of());
        } catch (AdapterException e) {
            feedError = e;
        }

        MediaType contentType = mediaType(fetched.contentType());
        if (isHtml(contentType)) {
            return fromHtml(fetched.baseUrl(requestedUrl), fetched);
        }
        if (contentType != null && contentType.getSubtype().toLowerCase(Locale.ROOT).endsWith("xml")) {
            // application/rss+xml, text/xml 등: 피드를 넣었는데 깨진 경우. 왜 못 읽었는지가 더 도움이 된다.
            throw feedError;
        }
        throw new AdapterException("피드도 HTML 페이지도 아님 (Content-Type: " + describe(fetched.contentType())
                + "). 사이트 첫 페이지나 피드 주소를 넣으세요");
    }

    private static List<FeedLink> fromHtml(String baseUrl, FetchResult fetched) {
        Document document = HtmlAdapter.parseDocument(fetched, baseUrl);
        Set<String> seen = new LinkedHashSet<>();
        List<FeedLink> feeds = new ArrayList<>();
        for (Element link : document.select("link[href][rel][type]")) {
            if (feeds.size() == MAX_FEEDS) {
                break;
            }
            FeedFormat format = FeedFormat.fromLinkType(link.attr("type"));
            if (format == null || !hasToken(link.attr("rel"), "alternate")) {
                continue;
            }
            Optional<String> url = normalizeUrl(link.absUrl("href"));
            if (url.isPresent() && seen.add(url.get())) {
                feeds.add(new FeedLink(url.get(), title(link.attr("title")), format));
            }
        }
        return feeds;
    }

    /** rel은 공백으로 나눈 낱말 목록이고 대소문자를 구분하지 않는다 ("Alternate", "alternate feed"). */
    private static boolean hasToken(String rel, String token) {
        for (String value : rel.trim().split("\\s+")) {
            if (value.equalsIgnoreCase(token)) {
                return true;
            }
        }
        return false;
    }

    /** 등록(SourceService)과 같은 형태로: 앞뒤 공백 제거, 한글 도메인 punycode. http/https 절대 주소가 아니면 뺀다. */
    private static Optional<String> normalizeUrl(String url) {
        if (url == null) {
            return Optional.empty();
        }
        String normalized = Source.toAsciiHost(url.strip());
        return Source.isHttpUrl(normalized) ? Optional.of(normalized) : Optional.empty();
    }

    /** 피드 제목은 HTML일 수 있다(Atom type="html", 엔티티). 태그를 지우고 엔티티를 푼다. */
    private static String feedTitle(SyndFeed feed) {
        String title = feed.getTitle();
        return title == null ? null : Jsoup.parseBodyFragment(title).text();
    }

    /**
     * 공백·제어 문자를 정리하고, 소스 이름 길이(Source.MAX_NAME_LENGTH)를 넘으면 자른다. 비면 null.
     * 화면이 이 제목으로 이름 칸을 채우므로 그대로 등록해도 검증에 걸리지 않게 한다.
     */
    static String title(String raw) {
        if (raw == null) {
            return null;
        }
        String title = SPACES.matcher(raw).replaceAll(" ").strip();
        if (title.isEmpty()) {
            return null;
        }
        if (title.length() > Source.MAX_NAME_LENGTH) {
            int end = Source.MAX_NAME_LENGTH;
            if (Character.isHighSurrogate(title.charAt(end - 1))) {
                end--;   // 이모지 등 두 칸짜리 글자를 반으로 자르지 않는다
            }
            title = title.substring(0, end).strip();
        }
        return title;
    }

    private static MediaType mediaType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return null;
        }
        try {
            return MediaType.parseMediaType(contentType);
        } catch (InvalidMediaTypeException e) {
            return null;
        }
    }

    /** Content-Type이 없거나 읽을 수 없으면 HTML로 읽어 본다(브라우저도 내용을 보고 판단한다). */
    private static boolean isHtml(MediaType contentType) {
        return contentType == null
                || contentType.equalsTypeAndSubtype(MediaType.TEXT_HTML)
                || contentType.equalsTypeAndSubtype(MediaType.APPLICATION_XHTML_XML);
    }

    /** 오류 메시지에 넣을 Content-Type. 상대가 정한 값이라 길이를 줄인다. */
    private static String describe(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "없음";
        }
        String value = SPACES.matcher(contentType).replaceAll(" ").strip();
        return value.length() > 100 ? value.substring(0, 100) + "…" : value;
    }
}
