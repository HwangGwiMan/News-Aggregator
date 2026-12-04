package io.github.hwanggwiman.newsaggregator.service.collector.dispatcher;

import io.github.hwanggwiman.newsaggregator.domain.CollectSettings;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.CollectResult;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 소스의 수집 일정을 바꾸는 짧은 트랜잭션들.
 *
 * <p>Dispatcher와 클래스를 나눈 이유: @Transactional은 스프링이 만든 프록시를 거쳐 호출될 때만 동작한다.
 * 같은 클래스 안에서 this.claimDue()처럼 부르면 프록시를 거치지 않아 트랜잭션이 열리지 않는다.
 *
 * <p>각 메서드는 엔티티 값만 바꾸고 save()를 부르지 않는다.
 * 트랜잭션 안에서 읽은 엔티티는 JPA가 변경을 감지(dirty checking)해 커밋할 때 UPDATE를 보낸다.
 */
@Service
public class SourceScheduleService {

    private static final Logger log = LoggerFactory.getLogger(SourceScheduleService.class);

    private final SourceRepository sourceRepository;

    public SourceScheduleService(SourceRepository sourceRepository) {
        this.sourceRepository = sourceRepository;
    }

    /**
     * 수집할 때가 된 소스를 최대 limit개 선점한다. 잠금은 이 트랜잭션 동안만 쥐고,
     * 그 사이 다음 수집 시각을 미뤄 두므로 커밋 뒤에는 다른 수집기가 가져가지 않는다.
     */
    @Transactional
    public List<Source> claimDue(Instant now, int limit) {
        List<Source> due = sourceRepository.findDueForUpdate(now, limit);
        due.forEach(source -> source.claim(now));
        return due;
    }

    /**
     * 304면 조건부 요청 값은 그대로 두고, 200이면 응답에서 받은 값으로 바꾼다(없었으면 지움).
     * 기사 저장(별도 트랜잭션)이 커밋된 뒤에 불리므로, 여기서 실패해도 다음 수집이 전체를 다시 받을 뿐 기사를 놓치지 않는다.
     *
     * @param collected 수집할 때의 설정. 그 사이 API로 URL이나 선택자가 바뀌었으면 이 결과는 기록하지 않는다
     */
    @Transactional
    public void recordSuccess(Long sourceId, CollectSettings collected, Instant now, CollectResult result) {
        Source source = lock(sourceId);
        if (settingsChangedDuringCollection(source, collected)) {
            return;
        }
        source.recordSuccess(now);
        if (!result.notModified()) {
            source.updateCacheValidators(result.validators().etag(), result.validators().lastModified());
        }
    }

    /** @param collected 수집할 때의 설정. 그 사이 API로 URL이나 선택자가 바뀌었으면 이 실패는 기록하지 않는다 */
    @Transactional
    public void recordFailure(Long sourceId, CollectSettings collected, Instant now, String error) {
        Source source = lock(sourceId);
        if (settingsChangedDuringCollection(source, collected)) {
            return;
        }
        source.recordFailure(now, error);
    }

    /**
     * 수집하는 동안 설정(URL, HTML 선택자)이 바뀌었다면, 이 결과는 옛 설정의 것이다. 새 설정에 옛 ETag를 붙이거나
     * 옛 설정의 실패를 새 설정의 실패로 세지 않도록 버린다. (설정을 바꿀 때 소스는 이미 바로 수집 대상이 됐다)
     * 옛 ETag가 남으면 다음 요청이 304를 받아 새 선택자가 페이지가 바뀔 때까지 적용되지 않는다.
     */
    private static boolean settingsChangedDuringCollection(Source source, CollectSettings collected) {
        CollectSettings current = source.collectSettings();
        if (current.equals(collected)) {
            return false;
        }
        log.info("수집 중 설정이 바뀌어 결과를 기록하지 않음 (소스 id={}): {} → {}", source.getId(), collected, current);
        return true;
    }

    /** 결과 기록과 API 수정이 겹쳐도 서로의 변경을 덮어쓰지 않도록 행을 잠그고 읽는다. */
    private Source lock(Long sourceId) {
        return sourceRepository.findByIdForUpdate(sourceId)
                .orElseThrow(() -> new IllegalStateException("소스 없음: id=" + sourceId));
    }
}
