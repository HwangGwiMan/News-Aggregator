package io.github.hwanggwiman.newsaggregator.service.source;

import io.github.hwanggwiman.newsaggregator.domain.HtmlSelectors;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.LabelResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.SourceCollector;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 소스 등록, 조회, 수정. 트랜잭션 경계는 여기에 둔다.
 *
 * <p>클래스 전체는 readOnly 트랜잭션이고, 쓰는 메서드만 따로 @Transactional을 붙인다.
 * readOnly면 Hibernate가 변경 감지를 위한 스냅샷을 만들지 않아 조회가 가볍다.
 *
 * <p>엔티티를 그대로 내보내지 않고 트랜잭션 안에서 SourceResponse로 바꿔 돌려준다.
 * 트랜잭션 밖에서 지연 로딩이 일어나거나, 내부 필드(etag 등)가 응답에 섞이지 않게 하기 위해서다.
 */
@Service
@Transactional(readOnly = true)
public class SourceService {

    /** V1 마이그레이션의 url unique 제약조건 이름. */
    static final String URL_UNIQUE_CONSTRAINT = "source_url_key";

    private final SourceRepository sourceRepository;
    private final SourceCollector sourceCollector;
    private final Clock clock;

    public SourceService(SourceRepository sourceRepository, SourceCollector sourceCollector, Clock clock) {
        this.sourceRepository = sourceRepository;
        this.sourceCollector = sourceCollector;
        this.clock = clock;
    }

    public List<SourceResponse> findAll() {
        return sourceRepository.findAllByOrderByIdAsc().stream().map(SourceResponse::from).toList();
    }

    public SourceResponse find(Long id) {
        return SourceResponse.from(sourceRepository.findById(id).orElseThrow(() -> new SourceNotFoundException(id)));
    }

    /** 라벨과 그 라벨이 붙은 소스 수. 이름순(Java 문자열 순서, SourceResponse.labels와 같은 순서). */
    public List<LabelResponse> findLabels() {
        return sourceRepository.countSourcesByLabel().stream()
                .sorted(Comparator.comparing(LabelResponse::name))
                .toList();
    }

    @Transactional
    public SourceResponse create(SourceCreateRequest request) {
        // 수집할 수 없는 유형은 등록해 봐야 매번 실패만 쌓이므로 미리 거른다. Adapter가 생기면 자동으로 허용된다.
        if (!sourceCollector.supports(request.type())) {
            throw new UnsupportedSourceTypeException(request.type());
        }
        // 중복 확인도 저장될 형태로 한다. 한글 도메인과 그 punycode는 같은 URL로 본다.
        String url = Source.toAsciiHost(request.url().strip());
        // 미리 확인하는 건 알아보기 쉬운 오류를 주기 위해서다. 동시 등록은 아래 DB 제약조건이 막는다.
        if (sourceRepository.existsByUrl(url)) {
            throw new DuplicateSourceUrlException(url);
        }
        // 유형과 선택자 설정의 짝은 요청 검증(@HtmlSelectorsMatchType)이 먼저 확인하고, 엔티티가 한 번 더 막는다.
        HtmlSelectors selectors = request.html() == null ? null : request.html().toDomain();
        // 첫 수집 시각 = 지금(Clock). 수집 대상을 고르는 Dispatcher와 같은 시계라야 등록 즉시 수집 대상이 된다
        Source source = new Source(request.name().strip(), request.type(), url, selectors, clock.instant());
        if (request.fetchIntervalMinutes() != null) {
            source.changeFetchInterval(request.fetchIntervalMinutes());
        }
        if (request.labels() != null) {
            source.changeLabels(request.labels(), clock.instant());
        }
        // id가 IDENTITY라 save() 순간에 INSERT가 나간다. 그래서 중복 예외도 save()에서 난다.
        translateUrlConflict(() -> sourceRepository.saveAndFlush(source), url);
        return SourceResponse.from(source);
    }

    /** 보낸 필드만 바꾼다(null = 그대로). */
    @Transactional
    public SourceResponse update(Long id, SourceUpdateRequest request) {
        Source source = lock(id);
        if (request.name() != null) {
            source.rename(request.name().strip());
        }
        String url = null;
        if (request.url() != null) {
            url = Source.toAsciiHost(request.url().strip());
            if (sourceRepository.existsByUrlAndIdNot(url, id)) {
                throw new DuplicateSourceUrlException(url);
            }
            source.changeUrl(url, clock.instant());
        }
        if (request.html() != null) {
            if (source.getType() != SourceType.HTML) {
                throw new HtmlSelectorsNotAllowedException(source.getType());
            }
            // 설정이 바뀌면 조건부 요청 값과 실패 기록을 지우고 바로 수집 대상이 된다(Source.changeHtmlSelectors).
            source.changeHtmlSelectors(request.html().toDomain(), clock.instant());
        }
        if (request.fetchIntervalMinutes() != null) {
            source.changeFetchInterval(request.fetchIntervalMinutes());
        }
        if (request.labels() != null) {
            // 라벨은 수집 설정이 아니므로 URL·선택자와 달리 수집 상태(조건부 요청 값, 다음 수집 시각)를 건드리지 않는다.
            source.changeLabels(request.labels(), clock.instant());
        }
        if (request.enabled() != null) {
            if (request.enabled()) {
                source.enable();
            } else {
                source.disable();
            }
        }
        translateUrlConflict(sourceRepository::flush, url);
        return SourceResponse.from(source);
    }

    /** 다음 수집 시각을 지금으로 당긴다. 요청 안에서 직접 수집하지 않으므로 Dispatcher의 "한 소스는 한 곳에서만 수집"이 지켜진다. */
    @Transactional
    public SourceResponse fetchNow(Long id) {
        Source source = lock(id);
        source.fetchNow(clock.instant());
        translateUrlConflict(sourceRepository::flush, null);
        return SourceResponse.from(source);
    }

    /** Dispatcher의 결과 기록과 겹쳐도 서로의 변경을 덮어쓰지 않도록 행을 잠그고 읽는다. */
    private Source lock(Long id) {
        return sourceRepository.findByIdForUpdate(id).orElseThrow(() -> new SourceNotFoundException(id));
    }

    /**
     * 커밋 전에 SQL을 미리 보내서(save/flush)
     * <ul>
     *   <li>updatedAt(JPA Auditing이 flush 때 채움)이 응답에 반영되게 하고</li>
     *   <li>URL 중복(사전 확인과 저장 사이에 다른 요청이 같은 URL을 넣은 경우)을 여기서 잡아 409로 바꾼다.
     *       커밋 때 나면 트랜잭션 밖이라 잡을 수 없다.</li>
     * </ul>
     *
     * @param url 이번에 저장하는 URL. URL을 바꾸지 않으면 null (그때 나는 제약조건 위반은 그대로 던짐)
     */
    private void translateUrlConflict(Runnable write, String url) {
        try {
            write.run();
        } catch (DataIntegrityViolationException e) {
            if (url != null && isUrlUniqueViolation(e)) {
                throw new DuplicateSourceUrlException(url);
            }
            throw e;
        }
    }

    /** 다른 제약조건 위반(예: CHECK)까지 중복으로 오해하지 않도록 제약조건 이름을 확인한다. */
    private static boolean isUrlUniqueViolation(DataIntegrityViolationException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException violation) {
                return URL_UNIQUE_CONSTRAINT.equals(violation.getConstraintName());
            }
        }
        return false;
    }
}
