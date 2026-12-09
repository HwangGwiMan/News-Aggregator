package io.github.hwanggwiman.newsaggregator.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 뉴스를 가져올 곳. 수집 주기와 실패 기록도 함께 관리한다. */
@Entity
@Table(name = "source")
public class Source extends BaseTimeEntity {

    /** DB 컬럼 source.name의 길이(varchar(100))와 같다. */
    public static final int MAX_NAME_LENGTH = 100;

    /** DB CHECK 제약조건(source_fetch_interval_minutes_check)과 같은 범위. */
    public static final int MIN_FETCH_INTERVAL_MINUTES = 5;
    public static final int MAX_FETCH_INTERVAL_MINUTES = 1440;
    public static final int DEFAULT_FETCH_INTERVAL_MINUTES = 30;
    /** 실패가 계속돼도 수집 간격은 이보다 길어지지 않는다. */
    public static final Duration MAX_BACKOFF = Duration.ofHours(24);

    /** scheme://authority 나머지. authority는 다음 '/', '?', '#' 전까지. */
    private static final Pattern SCHEME_AND_AUTHORITY = Pattern.compile("^([^:/?#]+://)([^/?#]*)(.*)$", Pattern.DOTALL);
    /** authority 끝의 :포트 (호스트와 나누는 데 쓴다). */
    private static final Pattern PORT_SUFFIX = Pattern.compile(":\\d*$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SourceType type;

    @Column(nullable = false, unique = true)
    private String url;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "fetch_interval_minutes", nullable = false)
    private int fetchIntervalMinutes = DEFAULT_FETCH_INTERVAL_MINUTES;

    /**
     * 다음 수집 시각. 새 소스는 만든 시각(생성자의 now)이라 바로 수집 대상이다.
     *
     * <p>DB now()에 맡기지 않는다: 수집 대상은 앱의 Clock으로 고르므로(Dispatcher), 첫 값을 DB 시계로 정하면 두 시계가
     * 어긋날 때(Docker Desktop처럼 DB가 다른 VM에서 돌 때) 방금 등록한 소스가 "아직 때가 아님"이 된다(#96).
     * 일정에 쓰는 시각은 모두 앱 시계 하나로 정한다. 그래서 V9에서 DB 기본값도 지웠다.
     */
    @Column(name = "next_fetch_at", nullable = false)
    private Instant nextFetchAt;

    @Column(name = "last_fetched_at")
    private Instant lastFetchedAt;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    @Column(name = "last_error")
    private String lastError;

    /** 마지막으로 성공한 200 응답의 ETag. 다음 요청의 If-None-Match로 보낸다. */
    @Column(length = 1024)
    private String etag;

    /** 마지막으로 성공한 200 응답의 Last-Modified. 다음 요청의 If-Modified-Since로 보낸다. */
    @Column(name = "last_modified", length = 1024)
    private String lastModified;

    /**
     * HTML 소스의 선택자 설정. jsonb 컬럼에 JSON으로 저장되고, Hibernate가 Jackson으로 record와 서로 바꾼다.
     * HTML 소스에만 있고 다른 유형은 null (DB CHECK 제약조건 source_html_selectors_check와 같은 규칙).
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "html_selectors")
    private HtmlSelectors htmlSelectors;

    /**
     * 사용자가 붙인 라벨 (Flyway V7 source_label). 기사는 소스를 통해 라벨을 따라간다.
     *
     * <p>@ElementCollection: 이름 말고 속성이 없는 값이라 엔티티로 만들지 않고 소스에 딸린 값 집합으로 둔다.
     * 기본이 지연 로딩이라 목록 조회는 SourceRepository.findAllByOrderByIdAsc가 함께 읽는다(N+1 방지).
     * 수집 설정이 아니므로 CollectSettings에 넣지 않는다 (바꿔도 다시 수집하지 않음).
     */
    @ElementCollection
    @CollectionTable(name = "source_label", joinColumns = @JoinColumn(name = "source_id"))
    @Column(name = "label", nullable = false, length = SourceLabels.MAX_LENGTH)
    private Set<String> labels = new HashSet<>();

    /** JPA 전용. Hibernate가 DB에서 읽은 값으로 객체를 만들 때 쓴다. */
    protected Source() {
    }

    /**
     * 선택자 설정이 필요 없는 유형(RSS 등)용.
     *
     * @param now 만든 시각(Clock). 첫 수집 시각이 된다
     */
    public Source(String name, SourceType type, String url, Instant now) {
        this(name, type, url, null, now);
    }

    /**
     * @param htmlSelectors HTML 소스는 필수, 다른 유형은 null
     * @param now           만든 시각(Clock). 첫 수집 시각이 된다
     */
    public Source(String name, SourceType type, String url, HtmlSelectors htmlSelectors, Instant now) {
        this.name = requireName(name);
        this.type = Objects.requireNonNull(type, "type");
        this.url = requireHttpUrl(url);
        this.htmlSelectors = requireSelectorsMatchType(this.type, htmlSelectors);
        this.nextFetchAt = Objects.requireNonNull(now, "now");
    }

    private static HtmlSelectors requireSelectorsMatchType(SourceType type, HtmlSelectors selectors) {
        if ((type == SourceType.HTML) != (selectors != null)) {
            throw new IllegalArgumentException("선택자 설정은 HTML 소스에만, 그리고 HTML 소스에는 반드시 있어야 함: " + type);
        }
        return selectors;
    }

    /**
     * 호스트에 ASCII가 아닌 글자(한글 도메인 등)가 있으면 호스트만 punycode(xn--...)로 바꾼다.
     * 예: {@code https://한글.kr/rss} → {@code https://xn--bj0bj06e.kr/rss}
     *
     * <p>소스 URL은 이 형태로 저장한다. Java URI, JDK HttpClient, robots.txt 주소 계산이 모두 ASCII 호스트만 다루고,
     * 한글/punycode로 각각 등록해도 같은 문자열이 되어 중복으로 걸린다. (기사 URL 정규화 UrlNormalizer와 같은 변환)
     *
     * <p>경로·쿼리는 건드리지 않는다. 호스트가 이미 ASCII이거나 URL 모양이 아니거나 바꿀 수 없는 호스트면
     * 입력을 그대로 돌려준다. 판단은 isHttpUrl이 한다. 여러 번 적용해도 결과가 같다.
     */
    public static String toAsciiHost(String url) {
        if (url == null) {
            return null;
        }
        Matcher matcher = SCHEME_AND_AUTHORITY.matcher(url);
        if (!matcher.matches()) {
            return url;
        }
        String authority = matcher.group(2);
        if (authority.chars().allMatch(c -> c < 0x80)) {
            return url;
        }
        // authority = [userinfo@]host[:port]. 호스트만 바꾼다 (userinfo는 IDN 규칙의 대상이 아님)
        int at = authority.lastIndexOf('@');
        String userInfo = authority.substring(0, at + 1);
        String hostAndPort = authority.substring(at + 1);
        Matcher port = PORT_SUFFIX.matcher(hostAndPort);
        String portPart = port.find() ? port.group() : "";
        String host = hostAndPort.substring(0, hostAndPort.length() - portPart.length());
        try {
            String asciiHost = IDN.toASCII(host, IDN.ALLOW_UNASSIGNED);
            return matcher.group(1) + userInfo + asciiHost + portPart + matcher.group(3);
        } catch (IllegalArgumentException e) {
            return url;   // 라벨이 너무 긴 경우 등. 그대로 두면 isHttpUrl이 거부한다
        }
    }

    /**
     * http/https 절대 URL인지 확인한다. 한글 도메인은 toAsciiHost로 바꾼 뒤 판단한다(저장되는 형태와 같게).
     * 요청 검증(dto.validation.HttpUrl)도 이 메서드를 써서, API 입력 검사와 엔티티 검사가 같은 규칙을 따르게 한다.
     */
    public static boolean isHttpUrl(String value) {
        if (value == null || value.isBlank() || !value.equals(value.strip())) {
            return false;
        }
        try {
            URI uri = new URI(toAsciiHost(value));
            String scheme = uri.getScheme();
            return uri.isAbsolute()
                    && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static String requireName(String name) {
        Objects.requireNonNull(name, "name");
        if (name.isBlank() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("이름은 공백이 아닌 " + MAX_NAME_LENGTH + "자 이하여야 함");
        }
        if (ControlCharacters.containsAny(name)) {
            // 요청 검증(@NoControlCharacters)이 먼저 막는다. NUL이 DB까지 가면 500이 되므로 마지막 방어선
            throw new IllegalArgumentException("이름에 제어 문자를 쓸 수 없음");
        }
        return name;
    }

    /** 검사하고, 저장할 형태(호스트는 ASCII)로 바꿔 돌려준다. */
    private static String requireHttpUrl(String url) {
        if (!isHttpUrl(url)) {
            throw new IllegalArgumentException("http/https 절대 URL이어야 함: " + url);
        }
        return toAsciiHost(url);
    }

    public void rename(String name) {
        this.name = requireName(name);
    }

    /**
     * 다른 URL로 바꾸면 이전 URL에 대한 기록은 모두 의미가 없어진다.
     * 조건부 요청 값과 실패 기록을 지우고, 새 URL을 바로 수집하도록 다음 수집 시각을 지금으로 당긴다.
     * 같은 URL이면 아무것도 바꾸지 않는다.
     */
    public void changeUrl(String url, Instant now) {
        String newUrl = requireHttpUrl(url);
        if (newUrl.equals(this.url)) {
            return;
        }
        this.url = newUrl;
        resetCollectState(now);
    }

    /**
     * 선택자를 바꾸면 URL을 바꿀 때처럼 조건부 요청 값과 실패 기록을 지우고 바로 수집 대상으로 만든다.
     * 조건부 요청 값을 남겨 두면 페이지가 바뀌지 않는 동안 304를 받아, 새 선택자가 적용되지 않는다.
     * 같은 설정이면 아무것도 바꾸지 않는다.
     */
    public void changeHtmlSelectors(HtmlSelectors selectors, Instant now) {
        requireSelectorsMatchType(type, Objects.requireNonNull(selectors, "selectors"));
        if (selectors.equals(this.htmlSelectors)) {
            return;
        }
        this.htmlSelectors = selectors;
        resetCollectState(now);
    }

    /** 수집 설정이 바뀌면 이전 설정으로 쌓은 기록은 의미가 없다. 지우고 다음 수집 시각을 지금으로 당긴다. */
    private void resetCollectState(Instant now) {
        this.etag = null;
        this.lastModified = null;
        this.consecutiveFailures = 0;
        this.lastError = null;
        this.nextFetchAt = now;
    }

    /**
     * 라벨 전체를 바꾼다 (정리·검사는 SourceLabels). 같은 집합이면 아무것도 바꾸지 않는다.
     *
     * <p>clear() 후 addAll()로 바꾸지 않고 빠진 것만 지우고 새것만 더한다. 컬렉션을 통째로 비우면 Hibernate가
     * 전부 지우고 다시 넣을 수 있어서, 바뀐 행만 DELETE/INSERT 되게 한다.
     *
     * <p>라벨은 source 행의 컬럼이 아니라서 행을 직접 "바뀜"으로 표시해야 수정 시각(updatedAt)이 갱신된다(touch).
     *
     * @return 바뀌었으면 true
     */
    public boolean changeLabels(Collection<String> labels, Instant now) {
        Set<String> next = SourceLabels.require(Objects.requireNonNull(labels, "labels"));
        if (next.equals(this.labels)) {
            return false;
        }
        this.labels.retainAll(next);
        this.labels.addAll(next);
        touch(now);
        return true;
    }

    /** 지금 설정으로 수집하면 결과가 어떤 설정의 것인지. 결과를 기록할 때 설정이 바뀌었는지 비교하는 데 쓴다. */
    public CollectSettings collectSettings() {
        return new CollectSettings(url, htmlSelectors);
    }

    /** 다음 수집 시각을 지금으로 당긴다. 실제 수집은 Dispatcher가 다음 실행 때 한다. */
    public void fetchNow(Instant now) {
        this.nextFetchAt = now;
    }

    public void enable() {
        this.enabled = true;
    }

    public void disable() {
        this.enabled = false;
    }

    public void changeFetchInterval(int minutes) {
        if (minutes < MIN_FETCH_INTERVAL_MINUTES || minutes > MAX_FETCH_INTERVAL_MINUTES) {
            throw new IllegalArgumentException("수집 주기는 " + MIN_FETCH_INTERVAL_MINUTES + "~"
                    + MAX_FETCH_INTERVAL_MINUTES + "분이어야 함: " + minutes);
        }
        this.fetchIntervalMinutes = minutes;
    }

    /**
     * 수집을 시작하기 전에 다음 수집 시각을 한 주기 뒤로 미뤄 둔다.
     * 다른 수집기(다른 서버)가 같은 소스를 또 가져가지 않게 하고, 수집 도중 죽어도 한 주기 뒤에 다시 대상이 된다.
     */
    public void claim(Instant now) {
        this.nextFetchAt = now.plus(fetchInterval());
    }

    public void recordSuccess(Instant now) {
        this.lastFetchedAt = now;
        this.consecutiveFailures = 0;
        this.lastError = null;
        this.nextFetchAt = now.plus(fetchInterval());
    }

    /**
     * 조건부 요청 값을 바꾼다. 받은 응답에 값이 없으면 null로 지운다.
     * 기사를 저장한 뒤에만 불러야 한다. 먼저 바꿨다가 저장이 실패하면, 다음 요청이 304를 받아 그 기사들을 놓친다.
     */
    public void updateCacheValidators(String etag, String lastModified) {
        this.etag = etag;
        this.lastModified = lastModified;
    }

    /** 실패할 때마다 다음 수집까지의 간격을 두 배로 늘린다(지수 백오프). 고장 난 사이트에 요청을 쏟아붓지 않기 위해서다. */
    public void recordFailure(Instant now, String error) {
        this.lastFetchedAt = now;
        this.consecutiveFailures++;
        this.lastError = error;
        this.nextFetchAt = now.plus(backoffDelay());
    }

    /** 주기 × 2^연속실패횟수, 최대 24시간. */
    Duration backoffDelay() {
        Duration delay = fetchInterval();
        for (int i = 0; i < consecutiveFailures; i++) {
            delay = delay.multipliedBy(2);
            // 실패 횟수가 아무리 커도 오버플로 없이 상한에서 멈춘다.
            if (delay.compareTo(MAX_BACKOFF) >= 0) {
                return MAX_BACKOFF;
            }
        }
        return delay;
    }

    private Duration fetchInterval() {
        return Duration.ofMinutes(fetchIntervalMinutes);
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public SourceType getType() {
        return type;
    }

    public String getUrl() {
        return url;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getFetchIntervalMinutes() {
        return fetchIntervalMinutes;
    }

    public Instant getNextFetchAt() {
        return nextFetchAt;
    }

    public Instant getLastFetchedAt() {
        return lastFetchedAt;
    }

    public int getConsecutiveFailures() {
        return consecutiveFailures;
    }

    public String getLastError() {
        return lastError;
    }

    public String getEtag() {
        return etag;
    }

    public String getLastModified() {
        return lastModified;
    }

    /** 이름순(Java 문자열 순서). DB 정렬 규칙(collation)에 따라 순서가 달라지지 않게 Java에서 정렬한다. */
    public List<String> getLabels() {
        return labels.stream().sorted().toList();
    }

    public HtmlSelectors getHtmlSelectors() {
        return htmlSelectors;
    }
}
