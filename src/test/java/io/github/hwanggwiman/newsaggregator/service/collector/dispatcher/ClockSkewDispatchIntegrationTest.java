package io.github.hwanggwiman.newsaggregator.service.collector.dispatcher;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.HttpRobotsPolicy;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import io.github.hwanggwiman.newsaggregator.support.MutableClock;
import io.github.hwanggwiman.newsaggregator.support.TestHttpServer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * #96: 앱(JVM) 시계와 DB 시계가 어긋나도, 등록한 소스가 바로 수집 대상이 되는지.
 *
 * <p>Docker Desktop(Windows·Mac)에서는 DB가 다른 VM에서 돌아 두 시계가 몇 초씩 어긋난다. 새 소스의 첫 수집 시각을
 * DB {@code now()}로 정하고 수집 대상은 앱 시계로 고르면, 앱 시계가 늦을 때 방금 등록한 소스가 "아직 때가 아님"이 되어
 * 테스트가 {@code claimed=0}으로 실패했다. 일정에 쓰는 시각을 모두 앱의 {@link Clock} 하나로 정하면 어긋남과 관계없다.
 *
 * <p>DB 시계는 바꿀 수 없으므로 반대로 앱 시계를 1시간 늦춰 어긋남을 크게 만든다.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, ClockSkewDispatchIntegrationTest.SkewedClockConfig.class})
class ClockSkewDispatchIntegrationTest {

    /**
     * 앱 시계가 DB 시계보다 1시간 늦은 상황. 앱의 Clock 빈(ClockConfig)처럼 마이크로초 단위로 둔다
     * (timestamptz가 마이크로초까지라, 나노초가 남으면 저장 후 다시 읽은 값과 달라진다).
     */
    static final MutableClock BEHIND_DB =
            new MutableClock(Instant.now().truncatedTo(ChronoUnit.MICROS).minus(Duration.ofHours(1)));

    @TestConfiguration(proxyBeanMethods = false)
    static class SkewedClockConfig {
        /** ClockConfig의 Clock 대신 쓰인다 (이름이 달라 덮어쓰기가 아니라 @Primary로 고른다). */
        @Bean
        @Primary
        Clock skewedClock() {
            return BEHIND_DB;
        }
    }

    @Autowired
    SourceService sourceService;

    @Autowired
    Dispatcher dispatcher;

    @Autowired
    SourceRepository sourceRepository;

    @Autowired
    ItemRepository itemRepository;

    @Autowired
    HttpRobotsPolicy robotsPolicy;

    private final TestHttpServer server = new TestHttpServer()
            .respondWithResource("/feed.xml", "application/rss+xml", "/feeds/collector-feed.xml");

    @AfterEach
    void tearDown() {
        server.close();
        robotsPolicy.clearCache();
        itemRepository.deleteAllInBatch();
        sourceRepository.deleteAllInBatch();
    }

    @Test
    void registeredSourceIsCollectedRightAwayEvenIfAppClockIsBehindDb() {
        Long id = sourceService.create(new SourceCreateRequest(
                "시계 차이", SourceType.RSS, server.url("/feed.xml"), null, null, null)).id();

        Source registered = sourceRepository.findById(id).orElseThrow();
        // 첫 수집 시각은 앱 시계로 정한 등록 시각 (DB now()라면 1시간 뒤가 된다)
        assertThat(registered.getNextFetchAt()).isEqualTo(BEHIND_DB.instant());

        DispatchResult result = dispatcher.dispatchDue();

        assertThat(result.claimed()).isEqualTo(1);
        Source collected = sourceRepository.findById(id).orElseThrow();
        assertThat(collected.getLastFetchedAt()).isEqualTo(BEHIND_DB.instant());
        assertThat(collected.getConsecutiveFailures()).isZero();
        assertThat(itemRepository.count()).isPositive();
    }
}
