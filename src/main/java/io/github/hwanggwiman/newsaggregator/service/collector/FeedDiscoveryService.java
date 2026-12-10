package io.github.hwanggwiman.newsaggregator.service.collector;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.dto.FeedDiscoveryRequest;
import io.github.hwanggwiman.newsaggregator.dto.FeedDiscoveryResponse;
import io.github.hwanggwiman.newsaggregator.dto.FeedDiscoveryResponse.FeedType;
import io.github.hwanggwiman.newsaggregator.repository.SourceIdAndUrl;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.FeedFormat;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.FeedLink;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.FeedLinkExtractor;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.CacheValidators;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchOutcome;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchResult;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.Fetcher;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsPolicy;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 피드 찾기: 사이트 주소를 받아 그 사이트가 알려 주는 RSS·Atom 피드 후보를 돌려준다. 저장하지 않는다.
 *
 * <p>요청은 선택자 미리보기(HtmlPreviewService)와 같은 단계를 거친다: robots.txt 확인(리다이렉트된 주소 포함) → Fetcher
 * (주소 제한, 리다이렉트 검사, 크기·시간 제한, 조건부 요청 없음). 그다음 FeedLinkExtractor가 후보를 찾고,
 * 같은 URL로 이미 등록된 소스를 한 번의 쿼리로 찾아 붙인다.
 *
 * <p>robots.txt를 확인하는 이유: 받을 것이 피드인지 HTML 페이지인지는 받아 봐야 알고, 페이지를 요청하는 다른 기능
 * (HTML 소스, 미리보기)과 규칙을 하나로 둔다. 한계: robots.txt가 막은 경로의 피드 주소를 직접 넣으면 422가 된다
 * (RSS 소스는 robots.txt를 보지 않으므로 등록은 된다).
 *
 * <p>후보를 하나씩 받아 피드인지 확인하지 않고, 링크가 없을 때 흔한 경로(/feed, /rss.xml)를 짐작해 요청하지도 않는다.
 * 요청이 후보 수만큼 늘어 응답이 느려지고(각각 최대 15초), 등록도 피드를 확인하지 않는다(첫 수집의 lastError로 알 수 있음).
 *
 * <p>트랜잭션이 없다: 외부 HTTP를 기다리는 동안 DB 연결을 붙잡지 않는다(등록 여부 조회는 그 쿼리만의 트랜잭션).
 * 실패는 그대로 던지고 상태 코드는 ApiExceptionHandler가 정한다(미리보기와 같은 기준).
 */
@Service
public class FeedDiscoveryService {

    private final RobotsPolicy robotsPolicy;
    private final Fetcher fetcher;
    private final FeedLinkExtractor extractor;
    private final SourceRepository sourceRepository;

    public FeedDiscoveryService(RobotsPolicy robotsPolicy, Fetcher fetcher, FeedLinkExtractor extractor,
            SourceRepository sourceRepository) {
        this.robotsPolicy = robotsPolicy;
        this.fetcher = fetcher;
        this.extractor = extractor;
        this.sourceRepository = sourceRepository;
    }

    public FeedDiscoveryResponse discover(FeedDiscoveryRequest request) {
        // 등록(SourceService)과 같은 형태로 바꿔서 요청한다: 앞뒤 공백 제거, 한글 도메인은 punycode
        String url = Source.toAsciiHost(request.url().strip());

        robotsPolicy.check(url);
        FetchResult fetched = fetchWithoutValidators(url);
        String baseUrl = fetched.baseUrl(url);
        List<FeedLink> links = extractor.extract(url, fetched);

        Map<String, Long> registered = registeredSourceIds(links);
        List<FeedDiscoveryResponse.Feed> feeds = links.stream()
                .map(link -> new FeedDiscoveryResponse.Feed(link.url(), link.title(), type(link.format()),
                        registered.get(link.url())))
                .toList();
        return new FeedDiscoveryResponse(baseUrl.equals(url) ? null : baseUrl, feeds);
    }

    private FetchResult fetchWithoutValidators(String url) {
        return switch (fetcher.fetch(url, CacheValidators.NONE, robotsPolicy::checkRedirect)) {
            case FetchOutcome.Modified(FetchResult result) -> result;
            // 조건부 헤더를 보내지 않으면 HttpFetcher가 304를 FetchException으로 바꾸므로 오지 않는다.
            case FetchOutcome.NotModified() -> throw new FetchException(url, "HTTP 304 (조건부 요청을 보내지 않음)");
        };
    }

    /** 후보 URL → 이미 등록된 소스 id. 등록할 때의 중복 검사와 같이 저장된 문자열과 그대로 비교한다. */
    private Map<String, Long> registeredSourceIds(List<FeedLink> links) {
        if (links.isEmpty()) {
            return Map.of();
        }
        List<String> urls = links.stream().map(FeedLink::url).toList();
        // source.url은 unique라 URL 하나에 소스 하나
        return sourceRepository.findIdAndUrlByUrlIn(urls).stream()
                .collect(Collectors.toMap(SourceIdAndUrl::url, SourceIdAndUrl::id));
    }

    /** 응답의 형식 이름은 dto에 따로 둔다(API 값과 수집기 내부 enum이 서로 끌려가지 않게). */
    private static FeedType type(FeedFormat format) {
        return switch (format) {
            case RSS -> FeedType.RSS;
            case ATOM -> FeedType.ATOM;
        };
    }
}
