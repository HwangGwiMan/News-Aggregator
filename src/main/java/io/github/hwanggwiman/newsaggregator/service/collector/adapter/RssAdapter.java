package io.github.hwanggwiman.newsaggregator.service.collector.adapter;

import com.rometools.rome.feed.synd.SyndContent;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.feed.synd.SyndLink;
import com.rometools.rome.io.FeedException;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.model.RawArticle;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * RSS 0.9x/1.0/2.0과 Atom 피드를 ROME으로 읽는다. (SourceType.RSS가 두 형식을 모두 맡는다)
 *
 * <p>보안: ROME은 기본적으로 DOCTYPE 선언이 있는 문서를 거부한다.
 * 외부 엔티티(XXE)로 서버 파일을 읽거나 엔티티 확장으로 메모리를 소모시키는 공격을 막기 위한 것이다.
 */
@Component
public class RssAdapter implements SourceAdapter {

    @Override
    public SourceType supportedType() {
        return SourceType.RSS;
    }

    /** 피드에는 링크가 절대 URL로 들어 있고 소스별 설정도 없어서 source는 쓰지 않는다. */
    @Override
    public List<RawArticle> adapt(Source source, FetchResult fetched) {
        SyndFeed feed = parseFeed(fetched);
        return feed.getEntries().stream()
                .map(this::toRawArticle)
                .toList();
    }

    /**
     * 본문을 피드로 읽는다. 피드 찾기(FeedLinkExtractor)도 "받은 것이 피드인가"를 이것으로 판단한다(인코딩 판단을 한 곳에 둠).
     *
     * @throws AdapterException 피드가 아니거나 읽을 수 없을 때
     */
    static SyndFeed parseFeed(FetchResult fetched) {
        // XmlReader가 BOM → XML 선언(encoding="EUC-KR" 등) → Content-Type 순서로 인코딩을 판단한다.
        // lenient=true: 선언과 헤더가 서로 어긋나도 최대한 읽는다. (실제 피드에서 흔하다)
        try (XmlReader reader = new XmlReader(
                new ByteArrayInputStream(fetched.body()), fetched.contentType(), true)) {
            return new SyndFeedInput().build(reader);
        } catch (FeedException | IOException | IllegalArgumentException e) {
            // IllegalArgumentException: 올바른 XML이지만 피드가 아닐 때(예: HTML 페이지) ROME이 던진다.
            throw new AdapterException("피드를 읽을 수 없음: " + e.getMessage(), e);
        }
    }

    private RawArticle toRawArticle(SyndEntry entry) {
        return new RawArticle(
                entry.getTitle(),
                link(entry),
                summary(entry),
                entry.getAuthor(),
                toInstant(entry.getPublishedDate() != null ? entry.getPublishedDate() : entry.getUpdatedDate()));
    }

    /** RSS의 link, Atom의 rel="alternate" 링크. 없으면 links 중 첫 번째. */
    private String link(SyndEntry entry) {
        if (entry.getLink() != null) {
            return entry.getLink();
        }
        return entry.getLinks().stream()
                .map(SyndLink::getHref)
                .findFirst()
                .orElse(null);
    }

    /** RSS description / Atom summary. 없으면 본문(content:encoded, Atom content)의 첫 번째. */
    private String summary(SyndEntry entry) {
        if (entry.getDescription() != null) {
            return entry.getDescription().getValue();
        }
        return entry.getContents().stream()
                .map(SyndContent::getValue)
                .findFirst()
                .orElse(null);
    }

    private Instant toInstant(Date date) {
        return date == null ? null : date.toInstant();
    }
}
