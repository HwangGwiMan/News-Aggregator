package io.github.hwanggwiman.newsaggregator.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/**
 * 스케줄러를 켰을 때 수집 작업이 설정한 간격으로 등록되는지 확인한다.
 * @SpringBootTest의 properties는 build.gradle.kts의 시스템 속성(enabled=false)보다 우선한다.
 * 간격을 1시간으로 두어 테스트 중에 시작 직후 한 번만 실행되게 한다(빈 DB라 아무것도 하지 않음).
 */
@SpringBootTest(properties = {
        "collector.scheduler.enabled=true",
        "collector.scheduler.fixed-delay=1h",
})
@Import(TestcontainersConfiguration.class)
class CollectorSchedulerConfigTest {

    @Autowired
    ScheduledTaskHolder scheduledTaskHolder;

    @Test
    void registersFixedDelayTaskWhenEnabled() {
        assertThat(scheduledTaskHolder.getScheduledTasks())
                .extracting(scheduled -> scheduled.getTask())
                .filteredOn(FixedDelayTask.class::isInstance)
                .map(FixedDelayTask.class::cast)
                .singleElement()
                .satisfies(task -> assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofHours(1)));
    }
}
