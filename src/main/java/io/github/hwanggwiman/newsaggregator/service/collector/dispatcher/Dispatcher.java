package io.github.hwanggwiman.newsaggregator.service.collector.dispatcher;

import io.github.hwanggwiman.newsaggregator.config.CollectorSchedulerProperties;
import io.github.hwanggwiman.newsaggregator.domain.CollectSettings;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.service.collector.CollectResult;
import io.github.hwanggwiman.newsaggregator.service.collector.SourceCollector;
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
            String error = e.getClass().getSimpleName() + ": " + e.getMessage();
            log.warn("소스 수집 실패 (id={}, {}): {}", source.getId(), source.getName(), error);
            scheduleService.recordFailure(source.getId(), settings, clock.instant(), error);
            return false;
        }
    }
}
