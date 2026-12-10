package io.github.hwanggwiman.newsaggregator.service.source;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.OpmlImportResponse;
import io.github.hwanggwiman.newsaggregator.repository.SourceIdAndUrl;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * OPML 가져오기·내보내기. 다른 피드 리더와 구독 목록을 주고받는다.
 *
 * <p>가져오기는 <b>후보만 돌려주고 저장하지 않는다</b>. 등록은 화면이 사용자가 고른 후보마다 등록 API로 한다:
 * 새 쓰기 경로가 생기지 않아 검증·중복(409)·라벨 규칙을 등록 하나에서만 관리하고, 사용자가 등록 전에 고르고 고칠 수 있다.
 * 피드를 받아 확인하지 않는다(외부 요청 없음): 등록도 확인하지 않고 첫 수집의 lastError로 알 수 있다.
 *
 * <p>내보내기는 RSS 소스만(꺼진 소스 포함). HTML 소스는 선택자 설정을 OPML로 나타낼 수 없고 다른 리더가 쓸 수도 없다.
 * 꺼진 소스를 넣는 이유: 소스 목록의 백업으로도 쓰므로. 다시 가져올 때 사용자가 고른다.
 */
@Service
public class OpmlService {

    /** 가져올 파일의 최대 크기. 피드 500개를 적은 OPML도 100KB 안팎이라 넉넉하다. */
    public static final int MAX_BYTES = 1024 * 1024;

    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final SourceRepository sourceRepository;
    private final Clock clock;

    public OpmlService(SourceRepository sourceRepository, Clock clock) {
        this.sourceRepository = sourceRepository;
        this.clock = clock;
    }

    /** 내보낸 파일: 내려받을 이름과 내용(UTF-8). */
    public record OpmlFile(String filename, byte[] content) {
    }

    /**
     * 요청 본문(OPML 파일 바이트)을 읽어 후보를 돌려준다. 트랜잭션 없음(등록 여부 조회는 그 쿼리만의 트랜잭션).
     *
     * @throws OpmlTooLargeException {@link #MAX_BYTES}를 넘을 때. 다 읽지 않고 한도 + 1바이트까지만 읽는다
     * @throws InvalidOpmlException  OPML이 아니거나 피드가 너무 많을 때
     */
    public OpmlImportResponse readCandidates(InputStream body) throws IOException {
        // Tomcat의 요청 크기 제한(maxPostSize)은 폼 요청에만 걸리므로 직접 센다
        byte[] bytes = body.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new OpmlTooLargeException(MAX_BYTES);
        }
        OpmlReader.Result result = OpmlReader.read(bytes);

        Map<String, Long> registered = registeredSourceIds(result.feeds());
        List<OpmlImportResponse.Feed> feeds = result.feeds().stream()
                .map(feed -> new OpmlImportResponse.Feed(feed.url(), feed.name(), feed.labels(),
                        registered.get(feed.url())))
                .toList();
        return new OpmlImportResponse(feeds, result.skipped());
    }

    /** RSS 소스(꺼진 소스 포함)를 OPML로. 라벨은 지연 로딩이라 트랜잭션 안에서 읽는다(목록 쿼리가 함께 읽음). */
    @Transactional(readOnly = true)
    public OpmlFile export() {
        List<OpmlWriter.Entry> entries = sourceRepository.findAllByOrderByIdAsc().stream()
                .filter(source -> source.getType() == SourceType.RSS)
                .map(OpmlService::entry)
                .toList();
        Instant now = clock.instant();
        return new OpmlFile("news-aggregator-" + FILE_DATE.format(now) + ".opml", OpmlWriter.write(entries, now));
    }

    private static OpmlWriter.Entry entry(Source source) {
        return new OpmlWriter.Entry(source.getName(), source.getUrl(), Set.copyOf(source.getLabels()));
    }

    /** 후보 URL → 이미 등록된 소스 id (피드 찾기와 같이 저장된 문자열과 그대로 비교, 쿼리 한 번). */
    private Map<String, Long> registeredSourceIds(List<OpmlReader.Candidate> feeds) {
        if (feeds.isEmpty()) {
            return Map.of();
        }
        List<String> urls = feeds.stream().map(OpmlReader.Candidate::url).toList();
        return sourceRepository.findIdAndUrlByUrlIn(urls).stream()
                .collect(Collectors.toMap(SourceIdAndUrl::url, SourceIdAndUrl::id));
    }
}
