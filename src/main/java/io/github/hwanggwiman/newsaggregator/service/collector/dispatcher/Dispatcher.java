package io.github.hwanggwiman.newsaggregator.service.collector.dispatcher;

import io.github.hwanggwiman.newsaggregator.config.CollectorSchedulerProperties;
import io.github.hwanggwiman.newsaggregator.domain.CollectSettings;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.service.collector.CollectResult;
import io.github.hwanggwiman.newsaggregator.service.collector.SourceCollector;
import io.github.hwanggwiman.newsaggregator.service.collector.adapter.AdapterException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsDisallowedException;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 수집 파이프라인의 Dispatcher 단계: 수집할 때가 된 소스를 골라 차례로 수집하고 결과를 기록한다.
 *
 * <ol>
 *   <li>선점: 짧은 트랜잭션으로 소스를 가져오며 다음 수집 시각을 미뤄 둔다</li>
 *   <li>수집: 트랜잭션 없이 SourceCollector 실행 (HTTP 대기 중 DB 연결/잠금을 쥐지 않음)</li>
 *   <li>기록: 성공(304 포함)이면 한 주기 뒤로, 실패면 간격을 늘려 다음 수집을 예약</li>
 * </ol>
 *
 * 이 클래스는 스케줄링을 모른다. 언제 부를지는 config.CollectorSchedulerConfig가 정하므로, 테스트에서는 직접 호출한다.
 */
@Service
public class Dispatcher {

    private static final Logger log = LoggerFactory.getLogger(Dispatcher.class);

    private final SourceScheduleService scheduleService;
    private final SourceCollector collector;
    private final Clock clock;
    private final int batchSize;

    public Dispatcher(SourceScheduleService scheduleService, SourceCollector collector, Clock clock,
            CollectorSchedulerProperties properties) {
        this.scheduleService = scheduleService;
        this.collector = collector;
        this.clock = clock;
        this.batchSize = properties.batchSize();
    }

    public DispatchResult dispatchDue() {
        List<Source> sources = scheduleService.claimDue(clock.instant(), batchSize);
        int succeeded = 0;
        for (Source source : sources) {
            if (collectOne(source)) {
                succeeded++;
            }
        }
        DispatchResult result = new DispatchResult(sources.size(), succeeded, sources.size() - succeeded);
        if (result.claimed() > 0) {
            log.info("수집 실행 완료: {}", result);
        }
        return result;
    }

    /**
     * 예외 종류와 관계없이(예상 못 한 오류 포함) 실패로 기록하고 다음 소스로 넘어간다.
     * 소스 하나의 문제 때문에 나머지 수집이 멈추지 않게 하기 위해서다.
     */
    private boolean collectOne(Source source) {
        // 선점 시점의 설정. 수집하는 동안 API로 바뀌면 결과를 기록하지 않는다(SourceScheduleService).
        CollectSettings settings = source.collectSettings();
        try {
            CollectResult result = collector.collect(source);
            scheduleService.recordSuccess(source.getId(), settings, clock.instant(), result);
            log.debug("소스 수집 성공 (id={}): {}", source.getId(), result);
            return true;
        } catch (RuntimeException e) {
            String error = failureMessage(e);
            if (isExpectedFailure(e)) {
                // 상대 사이트·피드 문제다. 우리 버그가 아니므로 스택은 남기지 않는다.
                log.warn("소스 수집 실패 (id={}, {}): {}", source.getId(), source.getName(), error);
            } else {
                // last_error에는 메시지를 넣지 않으므로, 원인은 여기(서버 로그)에서만 찾을 수 있다.
                log.error("소스 수집 중 예상 못 한 오류 (id={}, {})", source.getId(), source.getName(), e);
            }
            scheduleService.recordFailure(source.getId(), settings, clock.instant(), error);
            return false;
        }
    }

    /**
     * last_error에 남길 문구. last_error는 인증 없는 GET /api/sources의 lastError로 누구에게나 보인다.
     *
     * <p>사용자용 메시지라고 정한 예외(허용 목록)만 메시지를 그대로 쓰고, 나머지는 고정 문구로 둔다.
     * DB 예외 메시지에는 실행한 SQL과 넣으려던 행 전체가 들어가기 때문이다. 막을 예외를 고르는 방식은
     * 새 예외가 생길 때 빠뜨리기 쉬워서 쓰지 않는다. 클래스 이름은 화면에 의미가 없어 앞에 붙이지 않는다.
     */
    static String failureMessage(RuntimeException e) {
        if (isExpectedFailure(e)) {
            return e.getMessage();
        }
        // 클래스 이름은 원인을 짐작하는 데 쓰이고 내부 정보는 아니므로 남긴다.
        return "내부 오류로 수집 실패 (" + e.getClass().getSimpleName() + ")";
    }

    /** 소스 하나의 수집 실패로 정한 예외. 메시지는 만드는 곳에서 사용자용으로 다듬는다. */
    private static boolean isExpectedFailure(RuntimeException e) {
        return e instanceof FetchException || e instanceof AdapterException || e instanceof RobotsDisallowedException;
    }
}
