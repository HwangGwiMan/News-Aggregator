package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import java.util.Locale;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;

/** 피드 형식. 둘 다 RSS 소스(RssAdapter)로 수집한다. 피드 찾기 결과에서 사용자가 고를 때 참고로 보여 준다. */
public enum FeedFormat {
    RSS,
    ATOM;

    /** ROME이 알려 주는 형식 이름(rss_2.0, rss_1.0, atom_1.0 등)으로 판단한다. */
    static FeedFormat fromRomeFeedType(String feedType) {
        return feedType != null && feedType.toLowerCase(Locale.ROOT).startsWith("atom") ? ATOM : RSS;
    }

    /**
     * {@code <link rel="alternate">}의 type 값으로 판단한다. 피드가 아니면 null.
     * 대소문자를 무시하고 {@code ; charset=...} 같은 파라미터는 뗀다.
     */
    static FeedFormat fromLinkType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        try {
            MediaType mediaType = MediaType.parseMediaType(type);
            if (mediaType.equalsTypeAndSubtype(MediaType.APPLICATION_RSS_XML)) {
                return RSS;
            }
            if (mediaType.equalsTypeAndSubtype(MediaType.APPLICATION_ATOM_XML)) {
                return ATOM;
            }
            return null;
        } catch (InvalidMediaTypeException e) {
            return null;
        }
    }
}
