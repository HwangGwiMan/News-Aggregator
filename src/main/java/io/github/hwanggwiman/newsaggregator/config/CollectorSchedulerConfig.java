package io.github.hwanggwiman.newsaggregator.config;

import io.github.hwanggwiman.newsaggregator.service.collector.dispatcher.Dispatcher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/**
 * 자동 수집 스케줄 등록. collector.scheduler.enabled=true일 때만 켜진다.
 *
 * <p>@Scheduled 대신 코드로 등록하는 이유: 실행 간격을 설정 record(Duration)에서 그대로 받아 쓸 수 있다.
 * fixedDelay: 이전 실행이 끝난 뒤부터 간격을 세므로, 수집이 길어져도 실행이 겹치지 않는다.
 * 한 번의 실행에서 예외가 나도 스케줄러는 기록만 하고 다음 실행을 계속한다.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "collector.scheduler.enabled", havingValue = "true")
public class CollectorSchedulerConfig implements SchedulingConfigurer {

    private final Dispatcher dispatcher;
    private final CollectorSchedulerProperties properties;

    public CollectorSchedulerConfig(Dispatcher dispatcher, CollectorSchedulerProperties properties) {
        this.dispatcher = dispatcher;
        this.properties = properties;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(dispatcher::dispatchDue, properties.fixedDelay());
    }
}
