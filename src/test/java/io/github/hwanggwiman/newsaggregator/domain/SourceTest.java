package io.github.hwanggwiman.newsaggregator.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 수집 일정 계산은 엔티티 안에 있어서 DB 없이 검증할 수 있다. */
class SourceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");

    private final Source source = new Source("소스", SourceType.RSS, "https://example.com/rss", NOW);

    @Test
    void defaults() {
        assertThat(source.isEnabled()).isTrue();
        assertThat(source.getFetchIntervalMinutes()).isEqualTo(30);
        assertThat(source.getConsecutiveFailures()).isZero();
        assertThat(source.getLastError()).isNull();
        // 만든 시각이 곧 첫 수집 시각: 등록 즉시 수집 대상 (#96)
        assertThat(source.getNextFetchAt()).isEqualTo(NOW);
    }

    @Test
    void creationTimeIsRequired() {
        assertThatThrownBy(() -> new Source("소스", SourceType.RSS, "https://example.com/rss", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void claimPostponesNextFetchByOneInterval() {
        source.claim(NOW);

        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
    }

    @Test
    void successSchedulesNextFetchAfterOneInterval() {
        source.recordSuccess(NOW);

        assertThat(source.getLastFetchedAt()).isEqualTo(NOW);
        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
    }

    @ParameterizedTest(name = "연속 {0}회 실패 → {1}분 뒤")
    @CsvSource({
            "1, 60",
            "2, 120",
            "3, 240",
            "4, 480",
            "5, 960",
            "6, 1440",   // 1920분이 되지만 24시간에서 멈춘다
            "100, 1440", // 아무리 많이 실패해도 오버플로 없이 상한
    })
    void failureDoublesDelayUpTo24Hours(int failures, int expectedMinutes) {
        for (int i = 0; i < failures; i++) {
            source.recordFailure(NOW, "HTTP 500");
        }

        assertThat(source.getConsecutiveFailures()).isEqualTo(failures);
        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Duration.ofMinutes(expectedMinutes)));
        assertThat(source.getLastFetchedAt()).isEqualTo(NOW);
        assertThat(source.getLastError()).isEqualTo("HTTP 500");
    }

    @Test
    void longIntervalIsAlsoCappedAt24Hours() {
        source.changeFetchInterval(Source.MAX_FETCH_INTERVAL_MINUTES);

        source.recordFailure(NOW, "HTTP 500");

        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Source.MAX_BACKOFF));
    }

    @Test
    void successAfterFailuresResets() {
        source.recordFailure(NOW, "HTTP 500");
        source.recordFailure(NOW, "HTTP 500");

        Instant later = NOW.plus(Duration.ofHours(3));
        source.recordSuccess(later);

        assertThat(source.getConsecutiveFailures()).isZero();
        assertThat(source.getLastError()).isNull();
        assertThat(source.getNextFetchAt()).isEqualTo(later.plus(Duration.ofMinutes(30)));
    }

    @ParameterizedTest
    @ValueSource(ints = {Source.MIN_FETCH_INTERVAL_MINUTES, 60, Source.MAX_FETCH_INTERVAL_MINUTES})
    void acceptsIntervalWithinRange(int minutes) {
        source.changeFetchInterval(minutes);

        assertThat(source.getFetchIntervalMinutes()).isEqualTo(minutes);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, Source.MIN_FETCH_INTERVAL_MINUTES - 1, Source.MAX_FETCH_INTERVAL_MINUTES + 1})
    void rejectsIntervalOutOfRange(int minutes) {
        assertThatThrownBy(() -> source.changeFetchInterval(minutes))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- 소스 관리 (API) ----

    @ParameterizedTest
    @ValueSource(strings = {
            "http://example.com",
            "HTTPS://Example.com/rss?lang=ko",
            "http://127.0.0.1:8080/feed.xml",
            "https://example.com/한글/피드",
            "https://한글.kr/rss",
            "http://뉴스.한국:8080/feed",
    })
    void acceptsHttpUrls(String url) {
        assertThat(Source.isHttpUrl(url)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "ftp://example.com/feed.xml",
            "example.com/feed.xml",
            "/feed.xml",
            "https://",
            "http:///no-host",
            " https://example.com/rss",   // 앞뒤 공백은 서비스가 미리 지운다. 엔티티는 지운 값만 받는다
            "https://exa mple.com/rss",
    })
    void rejectsNonHttpUrls(String url) {
        assertThat(Source.isHttpUrl(url)).isFalse();
        assertThatThrownBy(() -> new Source("소스", SourceType.RSS, url, NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "https://한글.kr/rss,                https://xn--bj0bj06e.kr/rss",
            "http://뉴스.한국:8080/피드?q=한글#a, http://xn--vg1b002a.xn--3e0b707e:8080/피드?q=한글#a",
            "https://user@한글.kr:/rss,          https://user@xn--bj0bj06e.kr:/rss",
            // 이미 ASCII면 그대로 (여러 번 적용해도 같음)
            "https://xn--bj0bj06e.kr/rss,        https://xn--bj0bj06e.kr/rss",
            "https://Example.com/한글,           https://Example.com/한글",
            // URL 모양이 아니면 그대로 두고 판단은 isHttpUrl에 맡긴다
            "한글.kr/rss,                        한글.kr/rss",
    })
    void toAsciiHostConvertsOnlyNonAsciiHost(String url, String expected) {
        assertThat(Source.toAsciiHost(url)).isEqualTo(expected);
    }

    @Test
    void rejectsHostThatCannotBeConvertedToPunycode() {
        String url = "https://" + "가".repeat(64) + ".kr/rss";   // 라벨이 63자(DNS 한도)를 넘음

        assertThat(Source.toAsciiHost(url)).isEqualTo(url);
        assertThat(Source.isHttpUrl(url)).isFalse();
        assertThatThrownBy(() -> new Source("소스", SourceType.RSS, url, NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void koreanDomainIsStoredAsPunycode() {
        Source korean = new Source("한글 소스", SourceType.RSS, "https://한글.kr/rss", NOW);
        assertThat(korean.getUrl()).isEqualTo("https://xn--bj0bj06e.kr/rss");

        // 같은 주소를 한글로 다시 넣으면 바뀐 것이 아니므로 수집 상태를 지우지 않는다
        korean.recordFailure(NOW, "HTTP 500");
        korean.changeUrl("https://한글.kr/rss", NOW);
        assertThat(korean.getConsecutiveFailures()).isEqualTo(1);

        korean.changeUrl("https://뉴스.kr/rss", NOW);
        assertThat(korean.getUrl()).isEqualTo(Source.toAsciiHost("https://뉴스.kr/rss")).startsWith("https://xn--");
    }

    @Test
    void renameRejectsBlankOrTooLongName() {
        source.rename("새 이름");
        assertThat(source.getName()).isEqualTo("새 이름");

        assertThatThrownBy(() -> source.rename("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> source.rename("가".repeat(Source.MAX_NAME_LENGTH + 1)))
                .isInstanceOf(IllegalArgumentException.class);
        source.rename("가".repeat(Source.MAX_NAME_LENGTH));
    }

    @ParameterizedTest
    @ValueSource(strings = {"내\u0000피드", "벨\u0007", "두\n줄", "탭\t이름"})
    void rejectsControlCharactersInName(String name) {
        // 요청 검증이 먼저 막지만, 엔티티도 마지막 방어선으로 거부한다 (NUL이 DB까지 가면 500)
        assertThatThrownBy(() -> source.rename(name)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Source(name, SourceType.RSS, "https://other.example.com/rss", NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void changeUrlResetsStateOfPreviousUrl() {
        source.recordFailure(NOW, "HTTP 500");
        source.updateCacheValidators("\"v1\"", "Wed, 02 Dec 2026 10:00:00 GMT");
        Instant later = NOW.plus(Duration.ofMinutes(5));

        source.changeUrl("https://example.com/new-rss", later);

        assertThat(source.getUrl()).isEqualTo("https://example.com/new-rss");
        assertThat(source.getEtag()).isNull();
        assertThat(source.getLastModified()).isNull();
        assertThat(source.getConsecutiveFailures()).isZero();
        assertThat(source.getLastError()).isNull();
        assertThat(source.getNextFetchAt()).isEqualTo(later);
    }

    @Test
    void changeUrlToSameUrlKeepsState() {
        source.recordFailure(NOW, "HTTP 500");
        source.updateCacheValidators("\"v1\"", null);

        source.changeUrl("https://example.com/rss", NOW.plus(Duration.ofMinutes(5)));

        assertThat(source.getEtag()).isEqualTo("\"v1\"");
        assertThat(source.getConsecutiveFailures()).isEqualTo(1);
        assertThat(source.getNextFetchAt()).isEqualTo(NOW.plus(Duration.ofMinutes(60)));
    }

    // ---- HTML 선택자 설정 ----

    private static final HtmlSelectors SELECTORS = new HtmlSelectors("ul.news > li", null, null, null, null, null);

    private Source htmlSource() {
        return new Source("HTML 소스", SourceType.HTML, "https://example.com/news", SELECTORS, NOW);
    }

    @Test
    void selectorsAreRequiredForHtmlAndOnlyForHtml() {
        assertThat(htmlSource().getHtmlSelectors()).isEqualTo(SELECTORS);
        assertThat(source.getHtmlSelectors()).isNull();

        assertThatThrownBy(() -> new Source("HTML", SourceType.HTML, "https://example.com/", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Source("RSS", SourceType.RSS, "https://example.com/rss", SELECTORS, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void changeHtmlSelectorsResetsCollectState() {
        Source html = htmlSource();
        html.recordFailure(NOW, "AdapterException: 기사 선택자에 맞는 요소가 없음");
        html.updateCacheValidators("\"v1\"", "Wed, 02 Dec 2026 10:00:00 GMT");
        HtmlSelectors fixed = new HtmlSelectors("div.article-list article", null, null, null, null, null);
        Instant later = NOW.plus(Duration.ofMinutes(5));

        html.changeHtmlSelectors(fixed, later);

        assertThat(html.getHtmlSelectors()).isEqualTo(fixed);
        // 조건부 요청 값이 남으면 304를 받아 새 선택자가 적용되지 않는다.
        assertThat(html.getEtag()).isNull();
        assertThat(html.getLastModified()).isNull();
        assertThat(html.getConsecutiveFailures()).isZero();
        assertThat(html.getLastError()).isNull();
        assertThat(html.getNextFetchAt()).isEqualTo(later);
    }

    @Test
    void sameHtmlSelectorsKeepState() {
        Source html = htmlSource();
        html.recordFailure(NOW, "HTTP 500");
        html.updateCacheValidators("\"v1\"", null);

        html.changeHtmlSelectors(new HtmlSelectors(" ul.news > li ", "", null, null, null, null), NOW.plusSeconds(60));

        assertThat(html.getEtag()).isEqualTo("\"v1\"");
        assertThat(html.getConsecutiveFailures()).isEqualTo(1);
    }

    @Test
    void htmlSelectorsCannotBeSetOnOtherTypes() {
        assertThatThrownBy(() -> source.changeHtmlSelectors(SELECTORS, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(source.getHtmlSelectors()).isNull();
    }

    @Test
    void collectSettingsHoldUrlAndSelectors() {
        assertThat(htmlSource().collectSettings()).isEqualTo(new CollectSettings("https://example.com/news", SELECTORS));
        assertThat(source.collectSettings()).isEqualTo(new CollectSettings("https://example.com/rss", null));
    }

    @Test
    void fetchNowMovesNextFetchToNow() {
        source.recordSuccess(NOW);
        Instant later = NOW.plus(Duration.ofMinutes(1));

        source.fetchNow(later);

        assertThat(source.getNextFetchAt()).isEqualTo(later);
    }

    // ---- 라벨 ----

    @Test
    void labelsAreNormalizedAndReturnedSorted() {
        Source source = new Source("이름", SourceType.RSS, "https://example.com/rss", NOW);

        assertThat(source.changeLabels(java.util.List.of(" 경제 ", "IT", "경제", "공공"), Instant.now())).isTrue();

        assertThat(source.getLabels()).containsExactly("IT", "경제", "공공");
    }

    @Test
    void sameLabelsReportNoChange() {
        Source source = new Source("이름", SourceType.RSS, "https://example.com/rss", NOW);
        source.changeLabels(java.util.List.of("경제", "IT"), Instant.now());

        assertThat(source.changeLabels(java.util.List.of("IT", " 경제"), Instant.now())).isFalse();
        assertThat(source.changeLabels(java.util.List.of("IT"), Instant.now())).isTrue();
        assertThat(source.getLabels()).containsExactly("IT");
    }

    @Test
    void invalidLabelsAreRejectedAndKeepOldOnes() {
        Source source = new Source("이름", SourceType.RSS, "https://example.com/rss", NOW);
        source.changeLabels(java.util.List.of("경제"), Instant.now());

        assertThatThrownBy(() -> source.changeLabels(java.util.List.of("가".repeat(31)), Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(source.getLabels()).containsExactly("경제");
    }
}
