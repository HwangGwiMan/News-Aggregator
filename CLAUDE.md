# News-Aggregator

여러 뉴스 소스의 게시글을 수집해서 한곳에 모아 보여주는 개인 프로젝트.
학습 목적도 겸하므로, 구현할 때 **왜 그렇게 하는지 짧게 설명**해 줄 것.

## 기술 스택
- 언어/빌드: Java 21, Gradle (Kotlin DSL, Wrapper 사용)
- 백엔드: Spring Boot 4.2 + Spring Data JPA
- DB: PostgreSQL 18 (로컬은 `compose.yaml`, 테스트는 Testcontainers)
- HTTP 클라이언트: Spring `RestClient` (수집기 전용 빈 `collectorRestClient`, JDK HttpClient 기반)
- RSS/Atom 파싱: ROME 2.1.0 (마지막 릴리스 2023-03. 형식이 안정된 분야라 채택), HTML 정리: jsoup
- robots.txt 해석: crawler-commons 1.6 (RFC 9309. Apache Nutch, StormCrawler가 쓰는 라이브러리)
- DB 마이그레이션: **Flyway** (Liquibase 검토 후 Flyway로 결정 — SQL 기반이라 단순하고 PostgreSQL 단일 DB에 충분)
- 프론트엔드: Vue 3 + Vite (규칙은 `frontend/CLAUDE.md`). 같은 저장소의 `frontend/`에 둔다 (API와 화면을 한 PR로 바꾸고 함께 리뷰하기 위해. 클라이언트가 늘거나 배포 주기가 갈라지면 그때 분리)
- 배포: Docker 이미지 하나(화면 + API), Caddy(HTTPS 자동), compose (아래 "배포")

## 아키텍처: 수집 파이프라인
```
Dispatcher → Fetcher → Adapter → Normalizer → Item 저장
```
- **Dispatcher**: 어떤 소스를 언제 수집할지 결정하고 작업을 분배
- **Fetcher**: 소스에서 원본 데이터(RSS/HTML/API 응답)를 가져옴
- **Adapter**: 소스별 형식을 공통 모델로 변환 (소스 추가 = Adapter 추가)
- **Normalizer**: URL 정규화, 중복 판별 키 생성 등 데이터 정리
- **Item 저장**: 정규화된 기사를 DB에 저장 (중복 방지)

각 단계는 인터페이스로 분리해서 독립적으로 테스트할 수 있게 유지한다.

## 현재 상태
- 동작하는 것: 수집 파이프라인 전 단계(RSS/Atom·HTML 수집, 자동 수집, 조건부 요청, robots.txt 확인, 외부 요청 주소 제한), 기사 목록·검색 API(라벨 필터 포함), 소스 관리 API(HTML 선택자 미리보기, 라벨 포함), 배포 이미지·운영 compose(**인증 전이라 아직 공개 배포하면 안 됨**, 아래 "배포"). 기능별 규칙과 결정은 아래 "도메인 결정 사항", 코드 위치는 "구조"
- 이력(언제 무엇을 왜 바꿨나)은 git 커밋과 PR이 원본이다 (`git log --oneline`, squash merge라 기능 하나 = 커밋 하나)
- 작업 요약과 배운 점: **`docs/worklog.md`**
- 다음 작업은 **GitHub Issues**로 관리 (라벨 `backend`/`frontend`, 계획은 이슈 본문). 백엔드 쪽 현재 순서:
  - #28 운영 준비 (결정은 #28 댓글): #60 패키징 → **#61 API 인증**(다음 백엔드 작업) → #62 로그인 화면(프론트엔드 세션, #61의 계약이 정해지면 병렬) → 첫 배포(사용자)
  - 소스 라벨 화면은 #54 (프론트엔드 세션)
  - #30 CI의 남은 부분(프론트엔드 서식·린트 검사)은 프론트엔드 세션 몫 (아래 "CI")
- 프론트엔드(Vue 3)는 별도 세션에서 진행 (아래 "프론트엔드 작업" 참고)

## 도메인 결정 사항
- 기사 중복 판별은 **전역**: `item.dedup_key`(정규화 URL의 SHA-256, 16진수 64자)에 unique. 다른 소스가 같은 기사를 가져와도 한 번만 저장
- 시각은 `timestamptz` + Java `Instant`(UTC)로 저장하고, 표시할 때만 시간대 변환
- `Item → Source`는 `@ManyToOne(fetch = LAZY)` 단방향. `Source`에 기사 컬렉션은 두지 않음
- URL 정규화 규칙 (`UrlNormalizer`): 정규화 URL(`item.canonical_url`)은 중복 판별용이고, 링크는 `item.url`의 원본을 쓴다
  - 고정: 공백 제거, http/https만 허용, scheme/host 소문자, 한글 도메인 punycode, 기본 포트 제거, fragment 제거, 추적 파라미터 제거, `.`/`..` 정리, 퍼센트 인코딩 통일
  - 선택(같은 기사로 보기로 한 것): http→https 통일, `www.` 제거, 쿼리 이름순 정렬(같은 이름끼리는 순서 유지), 경로 끝 `/` 제거
  - 하지 않음: 경로 대소문자 통일, `m.` 등 모바일 도메인 제거
  - 추적 파라미터: `utm_*`, `fbclid`, `gclid`, `dclid`, `msclkid`, `yclid`, `igshid`, `mc_cid`, `mc_eid`, `_ga` (대소문자 무시). `ref`처럼 의미가 있을 수 있는 것은 제외
  - 정규화할 수 없는 URL은 `InvalidUrlException` → 파이프라인에서 해당 기사는 건너뛰고 기록
- 기사 정리 규칙 (`DefaultArticleNormalizer`):
  - url: 원본은 앞뒤 공백만 제거, 정규화 URL과 `dedup_key` 생성
  - title: HTML 태그 제거(jsoup), 문자 엔티티 변환, 공백/줄바꿈/`&nbsp;` 정리. **비어 있으면 저장하지 않음**
  - HTML을 한 번 더 이스케이프한 피드(CDATA 안의 `&lt;p&gt;`, 또는 `&amp;lt;p&amp;gt;`)는 한 번 풀면 태그가 글자로 남는다. **원문에 진짜 태그(요소)가 없고, 한 번 푼 글에 HTML 태그 모양이 있을 때만** 한 번 더 푼다(최대 한 번, title·summary 모두)
    - 태그 모양 = 흔한 태그(`p`, `span`, `div`, `a`, `br` 등)의 **닫는 태그** 또는 **속성 있는 여는 태그**. 속성 없는 여는 태그(`<div>`)만으로는 보지 않음 ("`<div>` 레이아웃"처럼 태그를 글자로 설명하는 제목 보호)
    - 원문에 진짜 태그가 있으면 이스케이프된 글자는 태그를 설명하는 글이므로 그대로 둔다 (아래 "글자 `<b>`" 결정과 같은 이유)
    - 받아들인 한계: 진짜 태그 없이 글자만 이스케이프한 글이 닫는 태그·속성 있는 태그를 설명하면 그 글자가 지워짐. 소스별 "이스케이프된 피드" 설정은 마이그레이션·API·화면이 필요해 쓰지 않음 (부족하면 다시 검토)
    - 고치기 전에 저장된 기사는 중복 판별 때문에 바뀌지 않는다. 그 소스의 기사를 지우고 `etag`/`last_modified`를 비워 다시 수집
  - summary: title과 같은 정리, 비면 null. 길이는 자르지 않음(화면에서 조절)
  - author: 공백 정리, 비면 null, 200자(문자 수 기준, DB `varchar(200)`)를 넘으면 자름
  - publishedAt: 현재보다 10분 넘게 미래면 null (화면에서는 수집 시각으로 대체)
  - 저장할 수 없는 기사는 `InvalidArticleException` (URL 오류는 cause로 감쌈) → 파이프라인은 이 예외 하나만 처리
- 기사 저장과 중복 처리 (`DefaultArticleStore`):
  - `INSERT ... ON CONFLICT (dedup_key) DO NOTHING` 네이티브 쿼리(`ItemRepository.insertIfAbsent`). 판정과 저장을 DB가 한 문장으로 처리해 동시 수집에도 안전
    - 쓰지 않는 방법: "조회 후 저장"(동시 실행 시 둘 다 저장 시도), "저장 후 예외 무시"(JPA는 DB 예외 시 트랜잭션 전체가 롤백 대상)
  - 중복이면 기존 행을 바꾸지 않음 (먼저 수집한 기사와 소스가 남음)
  - 소스 한 번 수집분 = 한 트랜잭션. 예상 못 한 오류면 전부 롤백하고 다음 수집에서 재시도
  - 네이티브 쿼리는 JPA Auditing을 거치지 않으므로 `created_at`/`updated_at`은 `Clock` 시각을 직접 넣음 (한 번 수집분은 같은 시각)
  - 결과는 `SaveResult(inserted, duplicates)`
- 기사 보관: **지금은 지우지 않는다** (기사 삭제 API·주기 삭제 없음)
  - 이유: 늘어나서 드는 비용은 저장 공간과 **2글자 이하 검색**(trigram 인덱스를 못 써 전체를 읽음)뿐이고, 목록·3글자 이상 검색은 인덱스라 기사 수에 거의 영향받지 않는다. 지우는 쪽은 아래 함정 때문에 설계가 필요하고, 보관 기간은 배포 환경(#28)이 정해져야 고를 수 있다
  - **다시 볼 기준** (하나라도 넘으면 삭제를 설계): 실제 환경에서 2글자 검색이 **200ms 초과**, 또는 `item` 표+인덱스가 **5GB 초과**
    - 기사 수로 정하지 않는 이유: 같은 20만 건이 측정 환경에 따라 약 70ms(#17)와 약 210ms(4코어 컨테이너, 요약 150자)로 갈렸다. 기사 수가 아니라 그 환경에서 잰 시간으로 본다
    - 크기 참고: 20만 건(제목 25자, 요약 150자)에 표 142MB + 인덱스 208MB(trigram GIN이 표보다 큼)
    - 확인 SQL: `select count(*), pg_size_pretty(pg_total_relation_size('item')), min(created_at) from item;` / 결과가 거의 없는 2글자로 `explain analyze select id from item where title ilike '%쀍쀍%' or summary ilike '%쀍쀍%' order by display_at desc, id desc limit 21;` (흔한 말은 일찍 20개를 채워 빨라 보이므로 결과가 없는 말로 재야 최악이 나옴)
  - 지울 때의 함정: 피드가 아직 내보내는 기사를 지우면 다음 수집에서 중복 판별을 통과해 **다시 저장**된다(`published_at`이 없으면 새 기사처럼 목록 맨 위에). 지운 기사의 `dedup_key`를 따로 남겨 저장할 때 함께 확인해야 한다 — 설계 메모는 #34 댓글
- 수집 흐름 (`SourceCollector.collect(source)`): (HTML이면 robots.txt 확인) → Fetcher → Adapter(소스 유형별, `adapt(source, fetched)`) → Normalizer → ArticleStore → `CollectResult(fetched, skipped, inserted, duplicates)`
  - 전체에 트랜잭션을 걸지 않음. HTTP를 기다리는 동안 DB 연결을 붙잡지 않도록 트랜잭션은 저장 단계에서만
  - 기사 하나가 잘못되면(`InvalidArticleException`) 그 기사만 건너뛰고 WARN 로그
  - 소스 전체 실패(`FetchException`, `AdapterException`, `RobotsDisallowedException`)는 아무것도 저장하지 않고 그대로 던짐 (처리는 Dispatcher가)
  - Adapter는 `SourceType`당 하나. 같은 유형이 둘이면 앱 시작 시 실패. 새 소스 유형 = `SourceAdapter` 빈 추가. Adapter가 없는 유형의 소스(등록 때 거부하므로 DB를 직접 고친 경우뿐)는 `AdapterException`(소스 실패)
- Fetcher (`HttpFetcher`): RSS/HTML/API 모두 HTTP GET이라 구현은 하나
  - 결과는 sealed interface `FetchOutcome`: `Modified(FetchResult)`(200) 또는 `NotModified`(304). 받는 쪽은 패턴 매칭 `switch`로 나눔
  - 본문은 바이트 그대로(`FetchResult`) 넘김. 인코딩(EUC-KR 등)은 XML 선언을 보고 Adapter가 해석
  - 안전장치 (`collector.http.*`): 연결 5초/읽기 10초 타임아웃, 응답 5MB 제한(Content-Length와 실제 읽은 양 모두 확인), User-Agent 명시, 내부 주소 금지, 리다이렉트 따라감(아래)
  - 실패 메시지: `가져오기 실패 [URL]: 이유`. URL은 앞에 한 번만. 메시지는 미리보기 `detail`과 `lastError`로 화면에 그대로 보인다
    - 응답을 받지 못한 실패(연결·타임아웃·DNS·TLS·내부 주소)의 이유는 `fetcher/RequestFailureReason`이 **원인 예외의 종류**로 정한다: `호스트를 찾을 수 없음`, `연결 시간 초과`, `응답 시간 초과`, `HTTPS 연결 실패 (인증서 등)`, `연결할 수 없음`, 내부 주소는 `BlockedAddressException`의 메시지, 그 밖은 `요청 실패 (클래스 이름)`. robots.txt 요청도 같은 것을 쓴다
    - 원인 예외의 **메시지는 넣지 않는다**: RestClient 메시지는 영어에 URL이 겹치고, JDK `ConnectException`은 메시지가 null이라 "null"이 붙고, 원인 메시지에 내부 정보가 섞일 수 있다. 예외의 원인 체인은 그대로 둔다(`isBlockedAddress()`가 봄)
    - 본문을 읽다가 실패하면 `응답을 받는 중 끊김 (시간 초과 등)` (본문을 읽는 곳이 직접 감쌈). 본문 도중의 읽기 타임아웃은 Spring이 스트림을 닫아 `IOException("closed")`만 남으므로 종류로 나눌 수 없다
    - `last_error`에도 같은 메시지가 그대로 들어간다 (클래스 이름 없이. 아래 Dispatcher)
- 외부 요청 주소 제한 (SSRF 방어, `fetcher/OutboundAddressPolicy` → `PublicAddressPolicy`, `fetcher/GuardedRedirectInterceptor`):
  - 수집기는 사용자가 등록한 URL로 서버가 직접 요청하므로, 막지 않으면 `localhost`·사설망·클라우드 메타데이터(`169.254.169.254`)를 읽는 통로가 된다 (API에 인증도 없음)
  - 호스트를 DNS로 풀어 나온 주소 중 **하나라도** 공개 주소가 아니면 요청하지 않는다 (공개/내부를 섞어 돌려주는 DNS 대비)
    - 막는 대역: IPv4 `0/8`, `10/8`, `100.64/10`(CGNAT), `127/8`, `169.254/16`, `172.16/12`, `192.0.0/24`, `192.168/16`, `198.18/15`, `224/4`(multicast), `240/4`(예약·브로드캐스트) / IPv6 `::/96`(`::`, `::1`, 옛 IPv4-compatible), `fc00::/7`, `fe80::/10`, `fec0::/10`, `ff00::/8`
    - IPv4를 품은 IPv6(IPv4-mapped `::ffff:0:0/96`, NAT64 `64:ff9b::/96`, 6to4 `2002::/16`)는 품은 IPv4로 다시 판단
    - 해석은 JDK HttpClient와 같은 `InetAddress.getAllByName`. JDK는 `2130706433`, `127.1`을 127.0.0.1로, `0177.0.0.1`은 (8진수가 아니라) 177.0.0.1로 읽는다 — 검사와 연결이 같은 해석기를 써야 판단이 갈리지 않으므로 문자열 패턴으로 막지 않는다
  - **리다이렉트는 인터셉터가 직접 따라간다**: HttpClient는 `Redirect.NEVER`. HttpClient가 따라가면 공개 주소가 `Location: http://127.0.0.1/`로 보낼 때 검사를 건너뛰기 때문
    - 301/302/303/307/308, GET/HEAD만, 최대 5번(RFC 9309 최소), 매번 주소 검사. 상대 `Location`은 현재 주소 기준, fragment는 버림. 요청 헤더(User-Agent, 조건부 요청)는 그대로 옮김
    - 요청 속성 `REDIRECT_CHECK_ATTRIBUTE`에 `RedirectCheck`가 있으면 다음 주소로 가기 전에 부른다. 순서는 **주소 검사 → 확인**(내부 주소의 robots.txt를 요청하지 않게). 첫 주소에는 부르지 않음. 확인이 던진 예외는 감싸지지 않고 그대로 나간다(RestClient는 인터셉터의 `IOException`만 `ResourceAccessException`으로 감쌈)
    - 마지막으로 요청한 주소를 **요청 속성** `GuardedRedirectInterceptor.FINAL_URI_ATTRIBUTE`에 남기고, Fetcher가 읽어 `FetchResult.finalUrl`로 넘긴다 (리다이렉트가 없으면 요청한 URL). 응답에 담지 않는 이유: `exchange`가 받는 응답은 Spring이 감싼 것이라 원래 응답을 꺼낼 수 없지만, 요청은 인터셉터가 받은 객체가 그대로 넘어온다(속성 맵도 같음)
    - 영구 이동(301/308)이어도 소스 URL은 바꾸지 않는다: 바뀐 URL이 이미 다른 소스면 unique 충돌, 사이트 쪽의 일시적 실수도 영구히 남음. 등록 전에는 미리보기의 `finalUrl`로 알 수 있음
    - 따라가지 않는 3xx(https→http, 5번 초과, `Location` 없음/잘못됨)는 그대로 돌려줌 → Fetcher는 `HTTP 3xx` 실패, robots.txt는 "따라가지 못한 리다이렉트" = 허용
    - `collectorRestClient`의 인터셉터라 Fetcher와 robots.txt 요청이 모두 보호된다
  - 막히면 `BlockedAddressException`(`IOException` 하위 → RestClient가 연결 실패처럼 감쌈) → Fetcher는 `FetchException`(소스 실패, `last_error`에 "내부 주소라 요청하지 않음: 호스트"), robots.txt는 "가져올 수 없음" = 전부 금지 (막힌 리다이렉트를 "따라가지 못한 리다이렉트"로 보지 않음)
    - 원인 확인은 `BlockedAddressException.isCauseOf(e)` (`FetchException`·`RobotsDisallowedException`의 `isBlockedAddress()`가 씀)
  - **예외 메시지에 풀린 주소를 넣지 않는다** (호스트만). 메시지는 미리보기 `detail`과 `last_error`(`GET /api/sources`)로 누구에게나 보이므로, 넣으면 인증 없이 내부 DNS를 조회하는 통로가 된다. 풀린 주소는 `PublicAddressPolicy`가 서버 로그(WARN)에만 남긴다
  - 등록 시점에는 검사하지 않음: DNS는 바뀔 수 있으므로 요청하는 순간에 검사
  - 설정 `collector.http.allow-private-addresses`(기본 `false`). 로컬에서 내 컴퓨터의 서버를 수집할 때만 켠다. 테스트는 `TestHttpServer`가 127.0.0.1이라 `build.gradle.kts`에서 `true`, 주소 제한을 확인하는 통합 테스트(`CollectorAddressGuardIntegrationTest`)만 다시 끔
  - **남는 한계**:
    - DNS rebinding — 검사와 HttpClient의 연결은 DNS를 따로 푼다. JVM DNS 캐시(기본 30초)가 살아 있는 동안은 둘이 같은 결과를 쓰지만, **캐시가 만료되는 순간**에 검사(캐시)와 연결(새로 풂)이 걸치면 DNS가 바꾼 내부 주소로 연결된다 (실험으로 확인, 결과와 코드는 #28 댓글). 틈은 약 0.1ms라 계속 시도해야 맞힐 수 있다 → 시도할 수 있는 곳은 사실상 미리보기 API뿐이고, 인증·속도 제한(#28)으로 막는다
      - 완전히 막으려면 검사한 주소로 연결해야 하는데, JDK HttpClient는 클라이언트별 DNS 해석기를 바꿀 수 없다 (JVM 전체 SPI는 DB 연결에도 영향). HTTP 클라이언트 교체는 인증 없이 공개할 때만 검토
      - JVM DNS 캐시를 늘려도(`networkaddress.cache.ttl`) 틈이 생기는 횟수만 줄고 없어지지 않으며, 사이트 주소가 바뀌면 그만큼 늦게 따라가므로 기본값을 둔다
    - 내부 호스트가 **있는지**는 알 수 있다: "DNS로 풀리지 않음 / 내부 주소라 막힘 / 연결 실패"의 메시지가 다르다. 하나로 합치면 정상 사용자도 "주소를 잘못 씀"과 "내부 주소라 막힘"을 구분하지 못하므로 받아들이고, 남는 위험은 API 인증(#28)으로 줄인다
- RSS Adapter (`RssAdapter`): 값은 정리하지 않고 그대로 꺼냄
  - link(없으면 links 첫 번째), summary는 description(없으면 content), publishedAt은 published(없으면 updated)
  - ROME은 DOCTYPE 선언을 거부(XXE 방지). DOCTYPE이 있는 옛 RSS 0.91 피드는 읽지 못함
- HTML Adapter (`HtmlAdapter`): 목록 페이지에서 소스별 CSS 선택자(`domain/HtmlSelectors`)로 기사를 꺼냄. 받은 HTML만 보므로 JavaScript로 그리는 페이지는 수집 못 함
  - 선택자: `itemSelector`(필수, 기사 하나를 감싸는 요소) 안에서 `linkSelector`(없으면 첫 `a[href]`), `titleSelector`(없으면 링크 요소), `summarySelector`(없으면 null), `publishedAtSelector`(없으면 null). jsoup `select`는 요소 자신도 검사하므로 기사 요소가 곧 `a`여도 됨
  - 값은 정리하지 않음: 제목/요약은 요소의 **내부 HTML** 그대로 넘기고 Normalizer가 태그 제거·엔티티 변환 (RSS description과 같은 경로. `text()`로 넘기면 글자 `<b>`가 태그로 오인되어 지워짐)
  - 링크: `absUrl("href")`. 기준은 **본문을 실제로 받은 주소**(`FetchResult.baseUrl(소스 URL)`: 리다이렉트됐으면 최종 URL, 모르면 소스 URL), 문서에 `<base href>`가 있으면 그것(jsoup이 처리, 상대 `<base href>`도 받은 주소 기준). 브라우저와 같은 기준이라, 다른 호스트·경로로 옮겨 간 사이트도 상대 링크가 맞게 풀림
  - 인코딩: `Content-Type`의 charset → 없거나 JVM이 모르면 jsoup이 BOM·`<meta charset>`으로 판단 (HTML 명세 우선순위)
  - 발행 시각(`HtmlDateTimeParser`): `datetime` 속성 → `content` 속성 → 글자. ISO-8601만 읽음(날짜·시각 사이 공백 허용). 시간대 없는 값은 소스의 `timeZone`이 있을 때만, 없으면 null. "3시간 전", "2026.12.04" 등은 null (틀린 시각보다 없는 편이 낫다)
  - **`itemSelector`에 맞는 요소가 0개면 `AdapterException`(소스 실패)**: 사이트 구조가 바뀐 것을 `last_error`로 알 수 있게. 링크 없는 기사는 Normalizer가 그 기사만 건너뜀
  - 한 페이지 최대 200개(`MAX_ITEMS`), 넘으면 앞의 200개 + WARN (선택자 실수로 페이지 전체를 긁는 것 방지)
  - 저장: `source.html_selectors jsonb`(Flyway V6) ↔ record `HtmlSelectors` (`@JdbcTypeCode(SqlTypes.JSON)`, Hibernate 7.4가 Jackson 3로 변환). HTML 소스에만 있고 다른 유형은 null — 엔티티 생성자와 DB `CHECK`가 같은 규칙
    - 선택자마다 컬럼을 두지 않은 이유: HTML 소스에서만 의미가 있고, 항목이 늘어도 마이그레이션이 필요 없음
    - API에는 같은 모양의 `dto/HtmlSelectorsDto`를 따로 둔다 (API 필드 이름과 저장 형식이 서로 끌려가지 않게)
  - 검증: 선택자 문법은 jsoup 파서(`HtmlSelectors.isValidSelector`, 요청 검증 `@CssSelector`도 같은 메서드), 최대 500자, 시간대는 `ZoneId.of`로 읽히는 이름(`@TimeZoneId`). 빈 선택자는 "기본값 사용"(null)
    - 제어 문자는 **CSS 공백(탭·줄 바꿈·CR·FF)만 허용**(여러 줄로 쓴 선택자를 받기 위해), 나머지는 400(`isValidSelector`에서 판단, `@CssSelector`는 따로 메시지). jsoup은 속성 값 안의 NUL(`a[title=x\u0000]`)을 문법 오류로 보지 않아 따로 막아야 함
- robots.txt 확인 (`fetcher/RobotsPolicy` → `HttpRobotsPolicy`, 설정 `collector.robots.*`):
  - 대상은 `SourceType.respectsRobotsTxt()`가 true인 유형(HTML, API). **RSS는 확인하지 않음**: 피드는 사이트가 가져가라고 내놓은 것이고, 피드 리더도 보지 않는다. 기준을 enum에 둬서 유형을 추가할 때 함께 정하게 함
  - 확인은 Fetcher **전에**(`SourceCollector`), **리다이렉트된 주소도 요청하기 전에** 확인한다. 금지면 페이지를 요청하지 않고 `RobotsDisallowedException` → Dispatcher가 실패로 기록(`last_error`에 robots.txt 주소, 백오프). 소스를 자동으로 끄지 않고 등록 시점에도 확인하지 않음 (사이트가 허용을 바꾸면 다음 수집에서 다시 됨)
    - 리다이렉트: 부르는 쪽이 `robotsPolicy::checkRedirect`를 `RedirectCheck`로 Fetcher에 넘기고(`fetch(url, validators, redirectCheck)`), 리다이렉트를 따라가는 인터셉터가 단계마다 부른다. RSS는 `RedirectCheck.NONE`. 같은 출처 안의 이동도 확인(경로 규칙이 다를 수 있음, 캐시라 추가 요청 없음)
    - `checkRedirect`는 판단·캐시·예외 종류(`isUnavailable()` 등)가 `check`와 같고 메시지만 다르다: `리다이렉트된 주소(옮겨 간 URL)를 robots.txt가 허용하지 않음 (robots.txt 주소)` / `리다이렉트된 주소(…)의 robots.txt를 가져올 수 없어 수집하지 않음 (…): 이유`. 사용자는 처음 보는 사이트의 robots.txt 주소만으로는 왜 막혔는지 알기 어렵기 때문. 옮겨 간 주소는 상대 사이트가 `Location`으로 알려 준 공개 정보라 넣어도 된다(DNS로 풀린 주소가 아님). 첫 주소의 메시지(`robots.txt가 이 페이지 수집을 허용하지 않음 (…)`)에는 URL을 넣지 않음(입력한 소스 URL이라 겹침)
    - 인터페이스의 `checkRedirect` 기본 구현은 `check`를 부른다 (테스트용 가짜를 람다로 만들 수 있게)
    - 확인을 빈으로 주입하지 않고 요청마다 넘기는 이유: `HttpRobotsPolicy`는 `collectorRestClient`를 쓰고, 그 RestClient를 만들 때 인터셉터가 필요하다. 인터셉터가 `RobotsPolicy` 빈을 받으면 서로를 기다린다(순환). 요청마다 넘기면 인터셉터는 robots.txt를 모르고, robots.txt 요청 자신은 확인 없이 보내므로 무한 확인도 없다
  - 해석은 crawler-commons(`SimpleRobotRulesParser`)에 맡김: 그룹 고르기, 가장 긴 규칙 우선, `*`/`$`. 우리 이름(`agent-name`, 기본 `NewsAggregator`)과 **정확히 같은** 그룹만 적용(대소문자 무시. `NewsAggregatorPro` 그룹은 우리 것이 아님), 없으면 `*`. 라이브러리는 이름을 소문자로만 받음
  - 상태 코드 (RFC 9309): 2xx → 내용대로 / 4xx(403 포함) → robots.txt 없음 = 전부 허용 / 429·5xx·연결 실패·타임아웃·내부 주소라 막힘 → 전부 금지(서버가 아픈데 긁지 않음) / 따라가지 못한 리다이렉트 → 허용
    - 수집기에게는 "규칙이 금지"와 "가져올 수 없어 금지"가 같은 `RobotsDisallowedException`(소스 실패, 백오프)이다. 이유는 `isUnavailable()`(가져올 수 없음, `RobotsDisallowedException.unavailable(...)`로 만듦)과 `isBlockedAddress()`로 알 수 있고, 사용자에게 이유를 알려 줘야 하는 미리보기만 이것으로 나눈다
  - 요청은 `collectorRestClient`(같은 User-Agent·타임아웃·리다이렉트 규칙). 앞 500KiB만 해석(`max-size`, 명세의 최소 요구)
  - 캐시: 메모리, 출처(scheme://host:port)별, 24시간(`cache-ttl`). 허용/내용 결과만 캐시하고 "가져올 수 없음"은 캐시하지 않음(백오프 뒤 다시 확인). 재시작하면 비지만 다시 받으면 되는 값이라 DB에 두지 않음
  - 테스트: 시각은 `support/MutableClock`으로 넘김. 통합 테스트는 `@AfterEach`에서 `HttpRobotsPolicy.clearCache()` (테스트 서버 포트가 재사용되면 이전 테스트의 robots.txt가 남을 수 있음)
- 조건부 요청 (`CacheValidators`, Flyway V3 `source.etag`/`source.last_modified`):
  - 마지막으로 성공한 200 응답의 `ETag`/`Last-Modified`를 **받은 문자열 그대로** 저장하고, 다음 요청에 `If-None-Match`/`If-Modified-Since`로 그대로 보냄 (시각으로 파싱하지 않음. 약한 ETag도 그대로). 둘 다 있으면 둘 다 보냄
  - 빈 값, 1024자(`CacheValidators.MAX_LENGTH` = DB `varchar(1024)`)를 넘는 값은 없는 것으로 봄
  - 304: Adapter/Normalizer/저장을 건너뛰고 **성공**으로 기록. 저장된 값은 유지
  - 200: 응답의 값으로 바꿈. 응답에 없으면 저장된 값도 지움
  - 조건부 헤더를 보내지 않았는데 온 304는 `FetchException`(실패)
  - 값 갱신은 **기사 저장이 커밋된 뒤** Dispatcher의 `recordSuccess` 트랜잭션에서. 먼저 갱신했다가 저장이 실패하면 다음 요청이 304를 받아 기사를 놓치기 때문 (반대 순서의 최악은 한 번 더 받는 것이고, 중복은 걸러짐). 실패 시에는 값을 바꾸지 않음
- 수집 일정 (`Source`, Flyway V2):
  - 컬럼: `fetch_interval_minutes`(기본 30, 5~1440 — 엔티티 검사와 DB `CHECK` 일치), `next_fetch_at`, `last_fetched_at`, `consecutive_failures`, `last_error`
  - "다음 수집 시각(`next_fetch_at`)"을 저장하고 `next_fetch_at <= now`로 고른다. 주기·백오프 계산은 엔티티 메서드에만 두고 쿼리는 단순하게 유지 (`where enabled` 부분 인덱스)
  - 새 소스는 DB 기본값 `now()`로 바로 수집 대상 (`@Generated`로 INSERT 후 다시 읽음)
  - 성공: 실패 횟수/오류 초기화, 다음 = 지금 + 주기
  - 실패: 실패 횟수 +1, `last_error`에 실패 문구(아래 Dispatcher), 다음 = 지금 + 주기 × 2^실패횟수 (최대 24시간, 오버플로 없음)
- Dispatcher (`Dispatcher.dispatchDue()`):
  - 선점(`SourceScheduleService.claimDue`): `FOR UPDATE SKIP LOCKED`로 수집할 소스를 잠그고 `next_fetch_at`을 한 주기 뒤로 미룬 뒤 바로 커밋. 여러 인스턴스가 동시에 돌아도 같은 소스를 두 번 수집하지 않고, 수집 중 앱이 죽어도 한 주기 뒤 다시 대상이 됨
  - 트랜잭션은 선점 / 소스별 결과 기록으로 짧게 나눔. HTTP 수집 동안 DB 연결과 행 잠금을 붙잡지 않음 (트랜잭션 메서드는 별도 빈에 둬야 프록시를 거침)
  - 소스는 한 번에 하나씩 순서대로 수집. 한 소스의 어떤 `RuntimeException`도 실패로 기록하고 다음 소스로 계속
  - 실패 문구(`Dispatcher.failureMessage`): `last_error`는 인증 없는 `GET /api/sources`의 `lastError`로 누구에게나 보인다
    - **허용 목록**: 예상한 실패(`FetchException`, `AdapterException`, `RobotsDisallowedException`)는 만드는 곳에서 사용자용으로 다듬은 메시지라 그대로 저장(클래스 이름 없이). 로그는 WARN, 스택 없음(상대 사이트·피드 문제라)
    - 그 밖의 예외는 `내부 오류로 수집 실패 (클래스 이름)`만 저장하고, 예외 전체(스택 포함)는 서버 로그 ERROR에만. DB 예외 메시지에는 실행한 SQL과 넣으려던 행 전체가 들어가기 때문
    - 막을 예외를 고르는 방식(차단 목록)을 쓰지 않는 이유: 새 예외가 생길 때 빠뜨리기 쉽다. 새 예상 실패를 만들면 허용 목록에 넣고 메시지를 사용자용으로 쓴다
  - 스케줄: `collector.scheduler.*` (enabled, fixed-delay 1분, batch-size 20). fixedDelay라 이전 실행이 끝나야 다음 실행이 시작됨
    - `@Scheduled` 대신 `SchedulingConfigurer`(`CollectorSchedulerConfig`)로 등록: 간격을 설정 record의 `Duration`에서 그대로 받기 위해
  - 테스트에서는 스케줄러를 끔 (`build.gradle.kts`의 테스트 시스템 속성 `collector.scheduler.enabled=false`). 필요하면 `dispatchDue()`를 직접 호출
- 소스 관리 (`SourceService`, `/api/sources`):
  - 등록: 이름/URL 앞뒤 공백 제거, 주기 생략 시 30분. 이름은 앞뒤 공백을 지운 뒤 제어 문자(안쪽 줄 바꿈·탭 포함)가 있으면 400(`@NoControlCharacters`, 엔티티도 거부): 한 줄로 보이는 값이라 붙여 넣을 때 딸려 온 끝의 줄 바꿈만 받아 주고 안쪽은 조용히 고치지 않고 알림. 수집할 Adapter가 없는 유형(지금은 API)은 거부 (`SourceCollector.supports`)
  - HTML 소스는 `html`(선택자 설정) 필수, 다른 유형은 보내면 400. 두 필드를 함께 봐야 해서 클래스 수준 제약 `@HtmlSelectorsMatchType`이 검사하고 오류를 `html` 필드에 붙임 (`errors` 형식 유지)
  - URL: http/https 절대 URL만 (`Source.isHttpUrl` — 엔티티와 요청 검증 `@HttpUrl`이 같은 규칙 사용). 저장될 형태(공백 제거, 아래 punycode 변환) 그대로 문자열로 비교해 중복이면 409
    - 한글 도메인은 **호스트만 punycode로 바꿔 저장**(`Source.toAsciiHost`, `https://한글.kr/rss` → `https://xn--bj0bj06e.kr/rss`). Java `URI`·JDK HttpClient·robots.txt 주소 계산이 ASCII 호스트만 다루기 때문. 검증·중복 비교·저장이 모두 바꾼 값으로 해서 한글/punycode로 각각 등록하면 409. 경로·쿼리는 바꾸지 않음. 응답도 punycode(한글 표시는 화면에서 결정)
    - 중복은 사전 조회로 알아보기 쉬운 오류를 주고, 동시 등록은 DB unique(`source_url_key`)가 막는다. 그 예외도 제약조건 이름을 확인해 409로 바꿈 (save/flush를 서비스 안에서 해야 잡을 수 있음. IDENTITY라 INSERT는 `save()` 순간에 나감)
  - 수정은 PATCH, 보낸 필드만 바꿈(null = 그대로). URL을 바꾸면 `etag`/`last_modified`/실패 기록 초기화 + 바로 수집 대상. 같은 URL이면 아무것도 안 바뀜
    - `html`을 보내면 설정 **전체**를 바꿈(일부 필드만 바꾸면 null이 "그대로"인지 "지움"인지 모호). 바뀌면 URL 변경과 같이 초기화 + 바로 수집 대상 — 조건부 요청 값이 남으면 페이지가 바뀌지 않는 동안 304를 받아 새 선택자가 적용되지 않기 때문. HTML이 아닌 소스에 보내면 400(`HtmlSelectorsNotAllowedException`, `errors`에 `html`)
  - 삭제는 제공하지 않음: 기사(`item.source_id` FK)가 참조하므로 `enabled=false`로 끈다
  - **라벨** (`domain/SourceLabels`, Flyway V7 `source_label`): 사용자가 소스에 붙이는 주제 이름. 기사는 소스를 통해 라벨을 따라간다
    - 저장: `Source`의 `@ElementCollection Set<String> labels` ↔ 표 `source_label(source_id, label)`(기본 키 둘 다, `label` 인덱스, 소스를 지우면 함께 지움). 이름 말고 속성이 없어 라벨 엔티티를 두지 않음(아무 소스도 안 쓰는 라벨을 치울 일이 없다)
    - **기사에는 저장하지 않는다**: 라벨을 바꾸면 이미 모은 기사에도 바로 적용되고, 수집 파이프라인·기사 삭제(#34 메모)와 얽히지 않음. 한계: 같은 기사를 두 소스가 가져오면 먼저 저장한 소스의 라벨만 따라간다(중복 판별이 전역)
    - 규칙: 유니코드 공백을 하나로 줄이고 앞뒤를 지운 뒤 1~30자(코드 포인트, DB `varchar(30)`과 같은 단위), 소스당 10개(같은 이름을 하나로 친 뒤), 제어 문자 금지(공백 정리 뒤라 줄 바꿈·탭은 이미 공백). **대소문자 구분**("AI"와 "ai"는 다름. 화면에서 기존 이름을 고르게 해서 줄임)
    - 요청 검증(`@SourceLabelsFormat`)과 엔티티(`Source.changeLabels`)가 같은 `SourceLabels` 함수를 쓴다. 어기면 400(`errors`에 `labels`, 문제마다 한 번씩)
    - 오류 메시지에 입력한 라벨이 들어가므로 `MessageTemplates.literal`로 `{`·`}`·`$`·`\`를 이스케이프한다. 검증 메시지는 템플릿이라 그대로 두면 `{키}`가 메시지 번들 값으로 바뀐다(`${식}`은 기본 설정에선 그대로지만 설정에 따라 EL로 해석)
    - 등록 `labels`는 선택(생략 = 없음). PATCH `labels`는 **전체를 바꿈**(null = 그대로, `[]` = 모두 지움. `html`과 같은 이유). 응답 `labels`는 이름순, 없으면 `[]`
    - 라벨은 수집 설정이 아니다: `CollectSettings`에 넣지 않고, 바꿔도 조건부 요청 값·실패 기록·다음 수집 시각을 건드리지 않음. 같은 라벨이면 아무것도 바뀌지 않음
    - 바꿀 때 컬렉션을 비우고 다시 넣지 않고 `retainAll` + `addAll`로 바뀐 행만 지우고 넣는다(Hibernate는 `clear()`하면 행을 모두 지우고 다시 넣음)
    - **라벨만 바꿔도 `updated_at`을 바꾼다** (`BaseTimeEntity.touch`): JPA Auditing은 엔티티 행이 UPDATE될 때만(`@PreUpdate`) 시각을 바꾸는데, 컬렉션만 바뀌면 컬렉션 표만 고치고 `source` 행은 UPDATE하지 않기 때문
    - 목록(`GET /api/sources`)은 `@EntityGraph(attributePaths = "labels")`로 라벨을 join해 한 쿼리로 읽음 (없으면 소스마다 라벨 쿼리, N+1)
    - 라벨 목록 `GET /api/labels`(`LabelController`): `[{name, sourceCount}]` 이름순(Java에서 정렬. DB 정렬 규칙(collation)에 맡기지 않음), 꺼진 소스도 센다. 화면의 필터 칩·입력 제안용. 만들고 고치는 것은 소스 API로
  - 지금 수집(`fetch-now`)은 `next_fetch_at = now`로 당기기만 함 (202). 요청 안에서 직접 수집하지 않아 "한 소스는 한 곳에서만 수집"이 유지됨
  - **동시 수정**: `Source`를 고치는 트랜잭션(API 수정, Dispatcher 결과 기록)은 모두 `SourceRepository.findByIdForUpdate`(FOR UPDATE)로 읽는다. Hibernate는 모든 컬럼을 UPDATE하므로 잠그지 않으면 나중 커밋이 먼저 커밋한 변경을 덮어씀(lost update). 라벨 수정도 같은 트랜잭션이라 Dispatcher 결과 기록과 서로 덮지 않음
  - Dispatcher 결과 기록 시 수집할 때의 설정(`domain/CollectSettings` = URL + HTML 선택자)과 현재 설정이 다르면(수집 중 API로 변경) 성공/실패 모두 기록하지 않음. 새 설정은 이미 바로 수집 대상
- HTML 선택자 미리보기 (`POST /api/sources/html-preview`, `service/collector/HtmlPreviewService`):
  - 본문 `{url, html}`. 검증은 등록과 같음(`@HttpUrl`, `HtmlSelectorsDto`), URL도 등록처럼 공백 제거 + 한글 도메인 punycode로 바꿔 요청. 성공은 `200`
  - 실제 수집과 같은 단계를 거치고 **저장만 하지 않음**: robots.txt 확인 → Fetcher(조건부 요청 없이, 리다이렉트된 주소도 robots.txt 확인) → `HtmlAdapter.extract` → Normalizer. 정리 규칙을 흉내 내지 않고 실제 Normalizer를 써야 "보이는 것 = 저장될 것"
    - `HtmlAdapter.extract(baseUrl, selectors, fetched)`: 저장된 `Source` 없이 꺼내는 메서드(`adapt`도 이것을 씀). 링크 기준은 수집과 같이 받은 주소(`fetched.baseUrl(url)`). 엔티티를 임시로 만들지 않으려고 값만 받음. 결과 `HtmlExtraction`은 자르기 전 맞은 수(`matchedCount`)도 담음
  - 응답 `HtmlPreviewResponse`: `finalUrl`(리다이렉트됐으면 실제로 받은 주소, 아니면 null — 화면이 입력값과 비교하지 않아도 되게. 입력은 서버가 공백 제거·punycode로 바꾸므로 단순 비교가 틀림), `matchedCount`, `maxItems`(200), `articleCount` + `articles`(정리된 기사, 앞 20개), `skippedCount` + `skipped`(`{position, url, reason}`, 앞 20개). `position`은 맞은 요소 중 몇 번째(1부터) — 제목이 없어 건너뛰는 기사도 페이지에서 찾을 수 있게
    - 건너뛰는 이유는 `InvalidArticleException.getReason()`(URL을 뺀 이유, 예: "제목 없음", "URL 오류 (비어 있음)")
    - 받은 HTML 원문과 정리 전 값은 돌려주지 않음 (남의 페이지를 대신 읽어 주는 프록시가 되지 않게)
  - 오류: **입력을 고쳐야 하면 `422`, 상대 사이트 문제면 `502`**
    - `422`: 맞는 요소 0개(`AdapterException`), robots.txt 규칙이 금지, 내부 주소라 막힘(페이지 요청이든 robots.txt 요청이든: `isBlockedAddress()`)
    - `502`: robots.txt를 가져올 수 없음(429·5xx·연결 실패·타임아웃: `RobotsDisallowedException.isUnavailable()`), 그 밖의 `FetchException`(404, 타임아웃, 크기 초과 등)
    - 내부 주소를 502로 두지 않는 이유: 상대 사이트가 실패한 게 아니라 우리가 거부한 것이고 사용자가 URL을 고쳐야 함. 502는 "나중에 다시"로 읽힘
    - robots.txt를 가져올 수 없는 경우는 명세상 "금지"라 수집기는 실패로 기록하지만, 미리보기에서 422로 두면 상대 서버가 잠깐 아픈 것인데 사용자가 설정을 의심하게 되므로 502
    - 수집 단계 예외는 Dispatcher가 안에서 잡으므로 컨트롤러까지 올라오는 것은 미리보기뿐
    - 본문(ProblemDetail)이 있는 502라 화면은 Vite 프록시의 "서버 연결 불가" 502와 Content-Type으로 구분할 수 있음
  - 요청 안에서 외부 HTTP를 기다림(robots.txt + 페이지, 각각 최대 연결 5초 + 읽기 10초). DB를 쓰지 않으므로 트랜잭션 없음. 저장하지 않으므로 "한 소스는 한 곳에서만 수집"과 충돌하지 않음
  - 인증이 없어 누구나 부를 수 있음: 주소 제한·크기 제한·원문 미반환으로 줄이고, 속도 제한은 API 인증과 함께 정함 (#28)
- 기사 목록 조회 (`GET /api/items?sourceId=&label=&q=&cursor=&size=`, `ItemController` → `ItemQueryService` → `ItemRepository.findPage`):
  - 정렬: **표시 시각(`item.display_at`) 내림차순, 같으면 `id` 내림차순**. 한 수집분은 `created_at`이 같아 동률이 흔하므로 `id`가 필수
  - 표시 시각 = `coalesce(published_at, created_at)`. DB 생성 컬럼(Flyway V4, `STORED`)으로 규칙을 한 곳에 둔다. 엔티티에서는 `@Generated` 읽기 전용
    - PostgreSQL 18은 생성 컬럼 기본이 `VIRTUAL`이고 VIRTUAL에는 인덱스를 못 건다. 그래서 `STORED`를 명시
  - 페이지 나누기는 **keyset**: `(display_at, id) < (:at, :id)` 행 비교. offset을 쓰지 않음(새 기사가 맨 위에 들어오면 중복·누락)
    - 커서는 `(displayAt, id)`를 Base64URL로 감싼 문자열(`dto/ItemCursor`). 클라이언트는 받은 `nextCursor`를 그대로 돌려주기만 함
    - `size+1`개를 읽어 다음 페이지 유무를 판단(개수 세는 쿼리 없음). 마지막 페이지면 `nextCursor: null`
  - 인덱스(V4): `(display_at desc, id desc)`, `(source_id, display_at desc, id desc)`. 후자가 외래 키 조회도 맡으므로 V1의 `item_source_id_idx`는 삭제
  - 조건이 있을 때만 where 절을 붙이는 JPQL(`ItemListQueryImpl`). `(:p is null or ...)`로 합치지 않음(범용 실행 계획에서 인덱스 조건을 못 씀)
  - 결과는 JPQL `select new`로 `ItemListRow`(평평한 record)를 받아 서비스가 `ItemResponse`(소스는 `{id, name}`로 중첩)로 바꿈. join 한 번이라 N+1 없음
  - `size`는 기본 20, 1~100. 범위 밖·해석 못 하는 커서·숫자가 아닌 값은 400(`errors`에 해당 필드). 없는 `sourceId`는 빈 목록. 빈 값(`?cursor=`, `?size=`)은 기본값
  - 요청 값은 `dto/ItemListRequest`(record, `@Valid @ModelAttribute`)로 받아 검증: `@Min/@Max`(size), `@ItemCursorFormat`(커서, `ItemCursor.decode`로 판단). 서비스는 HTTP를 모른다
  - 시각은 UTC ISO-8601 문자열로 응답(`publishedAt`은 null일 수 있음, `collectedAt` = `created_at`, `displayAt`). 시간대 변환은 화면에서
  - 오류 응답은 ProblemDetail(`application/problem+json`, `ApiExceptionHandler`가 `ResponseStatusException`도 같은 형식으로 바꿈)
  - 검색 `q` (`dto/SearchTerms`): 검색은 "조건이 하나 더 붙은 목록"이라 정렬·keyset·응답 형식이 목록과 같다 (관련도순 아님)
    - 유니코드 공백(전각 공백, `&nbsp;` 포함)으로 단어를 나누고 중복 제거. 단어마다 `(title ilike '%단어%' or summary ilike '%단어%')`, 단어끼리는 AND
    - 부분 일치라 형태소 분석 없이 조사가 붙은 말도 찾음("경제" → "경제가", "한국경제"). PostgreSQL 전문 검색(`tsvector`)은 한국어 분석기가 없어 쓰지 않음
    - 사용자가 넣은 `%`, `_`, `\`는 이스케이프해서 글자 그대로 찾음 (`escape '\'` 명시)
    - 최대 100자(공백을 하나로 줄인 뒤 문자 수), 단어 5개. 넘으면 400(`errors`에 `q`, `@SearchQueryFormat`). 비었거나 공백뿐이면 검색 안 함
    - 나눈 단어에 제어 문자가 있으면 400(한도 초과와 다른 메시지). 탭·줄 바꿈은 공백이라 단어 구분자로 쓰임
    - 인덱스(V5, `pg_trgm` 확장): `title`, `summary`에 각각 GIN `gin_trgm_ops` (조건이 OR라 컬럼별 인덱스를 BitmapOr로 합쳐 씀). JPQL은 `ilike`를 써야 함 — `lower(..) like`는 인덱스를 못 씀
    - 한계: **2글자 이하 검색어는 trigram이 없어 인덱스를 못 쓰고 전체를 읽음** (20만 건에서 약 70ms, 3글자 이상은 1ms 미만). 개인 프로젝트 규모라 받아들이고, 느려지면 `pg_bigm`(2글자 단위, 공식 이미지에 없어 직접 빌드 필요)을 검토
    - 검색어를 바꾸면 커서는 처음부터(클라이언트가 `cursor` 없이 요청)
  - 라벨 `label`: 그 라벨이 붙은 소스(꺼진 소스 포함)의 기사. `sourceId`, `q`와는 AND. 하나만 받음(여러 개면 AND/OR가 모호)
    - 소스에 저장할 때와 같이 정리(`SourceLabels.normalize`)해서 찾는다. 비었거나 공백뿐이면 조건 없음, 없는 라벨은 빈 목록, 저장될 수 없는 값(31자 이상, 제어 문자)은 400(`errors`에 `label`, `@LabelFormat`)
    - **두 번에 나눠 찾는다**: 라벨 → 소스 id 목록(`SourceRepository.findIdsByLabel`), 그다음 기사를 `source_id in (...)`으로. 없으면 기사 쿼리를 하지 않음
      - 기사 쿼리 안에서 `exists (select 1 from source_label ...)`로 거르면 플래너가 "라벨 하나 ≈ 소스 하나 ≈ 기사의 1/소스 수"로 어림하고 최신순 인덱스를 따라 읽는다. 그 라벨의 소스 기사가 적거나 오래됐으면 기사 전체를 읽음 — 20만 건·소스 50개에서 약 80ms, 없는 라벨 약 50ms
      - id를 넘기면 소스별 통계로 고른다: 기사가 적은 소스는 `(source_id, display_at, id)` 인덱스 + 정렬(0.1ms), 많으면 최신순 인덱스(0.1ms). 쿼리가 하나 늘지만 `source_label` 인덱스 조회라 무시할 만함
      - 라벨 + 결과 없는 2글자 검색은 약 70ms (2글자 검색의 기존 한계와 같음)
    - 응답 `ItemResponse`에는 라벨을 싣지 않는다: 화면이 불러오는 소스 목록으로 소스 id → 라벨을 잇는다(기사마다 라벨을 싣지 않음)
  - 화면 규칙: `summary`/`title`은 일반 텍스트이므로 Vue에서 `{{ }}`로만 출력하고 `v-html`은 쓰지 않는다. 원문 링크는 `rel="noopener noreferrer"`
- 현재 시각이 필요한 코드는 `Instant.now()` 대신 `Clock` 빈(`config/ClockConfig`)을 주입받는다 (테스트에서 `Clock.fixed`로 고정)
  - `Clock` 빈은 **마이크로초 단위**(`ClockConfig.systemMicros()`): PostgreSQL `timestamptz` 정밀도와 맞춰 저장 직후 응답과 다시 읽은 값이 같게 함
  - JPA Auditing(`createdAt`/`updatedAt`)도 같은 `Clock`을 씀 (`JpaAuditingConfig`의 `DateTimeProvider`)

## API 규칙
- 경로는 `/api/{복수형 자원}` (예: `/api/sources`). 요청/응답 본문은 `dto`의 record, 엔티티는 내보내지 않음 (응답 변환은 서비스의 트랜잭션 안에서)
- 상태 코드: 생성 `201` + `Location`, 나중에 처리되는 요청 `202`, 검증 실패/읽을 수 없는 본문 `400`, 없음 `404`, 중복 `409`, 형식은 맞지만 이 설정으로 처리할 수 없음 `422`(사용자가 입력을 고쳐야 함), 상대 사이트에서 받지 못함 `502`
- 오류 응답은 모두 `ProblemDetail`(RFC 9457, `application/problem+json`): `controller/ApiExceptionHandler`(`ResponseEntityExceptionHandler` 상속)
  - 서비스 예외는 HTTP를 모르는 일반 예외로 두고, 상태 코드는 `ApiExceptionHandler`에서만 정함
  - 검증 실패는 `errors: [{field, message}]`로 틀린 필드를 한 번에 알려 줌. 본문을 읽지 못하면(잘못된 JSON, 없는 enum 값) 파서 메시지를 숨기고 안내 문구로
- 조회 조건(쿼리 파라미터)도 `@Valid @ModelAttribute` record로 받는다. 범위 오류·형식 오류·타입 변환 실패가 모두 같은 `errors` 형식으로 나옴 (`@RequestParam`에 제약을 직접 달면 오류 종류마다 예외가 갈라짐)
  - record는 생성자로 값을 받으므로 타입 변환 실패가 하나라도 있으면 나머지 검증은 실행되지 않는다 (형식 오류가 먼저 보고됨)
  - 타입 변환 실패 메시지는 내부 클래스 이름이 섞여 있어 "형식이 올바르지 않습니다"로 바꿈 (`ApiExceptionHandler`)
- 입력 검증: 요청 record에 Bean Validation(`@Valid`). 숫자/길이 제한은 엔티티 상수(`Source.MAX_NAME_LENGTH` 등)를 그대로 써서 엔티티/DB 규칙과 맞춤. 엔티티 검사는 마지막 방어선으로 유지
  - **저장하거나 쿼리 인자로 쓰는 문자열 입력은 제어 문자를 검증으로 막는다** (판단은 `domain/ControlCharacters`). NUL은 PostgreSQL 문자열·jsonb가 받지 않아 DB까지 가면 400이 아니라 500(처리되지 않은 예외)이 된다. NUL 말고도 막는 이유: 이름·검색어·선택자에 들어갈 이유가 없고 화면에 보이지 않음. 줄 바꿈·탭 허용은 필드마다 정함(한 줄 값은 거부, 공백으로 나누는 값은 구분자, CSS 선택자는 허용). 새 문자열 입력을 만들면 함께 정한다
    - 메시지는 "…에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다"로 따로 둔다: 보이지 않는 글자라 "형식이 올바르지 않음" 같은 일반 문구로는 원인을 찾기 어렵다
    - DB 오류(SQLState `22021`/`22P05`)를 400으로 바꾸는 처리기는 두지 않는다: 필드 없는 400은 어느 칸을 고칠지 알려 주지 못하고, 다른 DB 오류의 처리 경로까지 정해야 한다. 필드별 검증 + 실제 DB까지 가는 통합 테스트(`ControlCharacterInputIntegrationTest`)로 막는다
  - 기본 검증 메시지는 요청의 `Accept-Language`/서버 로케일을 따름 (직접 만든 제약은 한국어 메시지)
- 테스트: HTTP 계약은 `@WebMvcTest` + `@MockitoBean` 서비스 + `MockMvcTester`, 규칙은 `@SpringBootTest` + Testcontainers 통합 테스트
- 수동 테스트 요청 모음: `http/*.http` (IntelliJ Ultimate HTTP Client / VS Code REST Client)

## 실행 방법
- 로컬 DB 실행: `docker compose up -d`
- 앱 실행: `./gradlew bootRun` (Windows: `gradlew.bat bootRun`)
- 빌드+테스트: `./gradlew build` (테스트는 Testcontainers가 PostgreSQL을 직접 띄우므로 Docker 필요)
- DB 접속 정보는 환경변수 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`로 덮어쓸 수 있음
- 내 컴퓨터(localhost 등 내부 주소)의 서버를 소스로 수집하려면 환경변수 `COLLECTOR_HTTP_ALLOWPRIVATEADDRESSES=true` (기본은 내부 주소 금지)
- API 수동 테스트: 앱 실행 후 `http/sources.http`(소스 등록 → 1분 안에 자동 수집, HTML 선택자 미리보기), `http/items.http`(기사 목록)의 요청 실행
- 운영 배포: 아래 "배포"

## 배포 (`Dockerfile`, `deploy/`)
- **API 인증(#61)이 들어가기 전에는 인터넷에 공개 배포하지 않는다.** 지금은 누구나 소스를 등록·수정하고 미리보기로 서버가 요청하게 할 수 있다 (남는 위험은 위 "외부 요청 주소 제한"의 "남는 한계")
- 결정 (#28 댓글): 인터넷에 공개하는 서버 하나, 쓰는 사람은 한 명. **이미지 하나**에 화면과 API를 넣는다 — 같은 출처라 CORS가 필요 없고 쿠키 로그인이 단순하며 배포 단위가 하나. 따로 배포하는 이점(CDN, 배포 주기 분리)은 쓸 일이 거의 없음
- `Dockerfile` (다단계): Node(`lts`, CI frontend job과 같음)로 `npm ci` + `npm run build`(타입 검사 포함) → JDK 21로 `dist`를 `src/main/resources/static`에 넣고 `bootJar` → JRE 21 이미지에 jar만, root가 아닌 사용자로 실행, 힙은 컨테이너 메모리의 75%(`-XX:MaxRAMPercentage`)
  - 프론트 빌드를 `./gradlew build`에 묶지 않는다: 묶으면 로컬·CI의 백엔드 빌드에도 Node가 필요하다. 합치는 곳은 Dockerfile 하나
  - 이미지 빌드에서 테스트는 돌리지 않는다: 테스트는 Testcontainers라 Docker가 필요하고, CI와 로컬 `./gradlew build`가 돌린다
  - `.dockerignore`: `node_modules`, `build`, `frontend/dist`, `.git`, `.env` 등 (로컬 결과물·비밀값이 이미지에 섞이지 않게)
- 화면 파일 (`config/SpaResourceConfig`): Spring이 `classpath:/static/`을 내보낸다. 로컬 개발(`bootRun`)에는 `static`이 없어 화면 주소가 404지만, 개발은 Vite 개발 서버로 하므로 상관없다
  - `/assets/**`: Vite가 이름에 내용 해시를 붙이므로 1년 캐시(`public, immutable`). 없는 파일은 404 (HTML을 스크립트로 받지 않게 fallback 없음)
  - 그 밖의 파일(`index.html`, `favicon.ico`): `no-cache` (배포 직후 옛 `index.html`이 옛 해시 파일을 가리키지 않게)
  - **SPA fallback**: 파일이 없고 화면 주소로 보이면 `index.html`. 화면 주소 = 첫 부분이 `api`·`actuator`가 아니고(대소문자 무시) 마지막 부분에 점이 없음. 그래서 없는 `/api/...`는 지금처럼 404 ProblemDetail, `/robots.txt`·`/x.js` 같은 없는 파일도 404. `/`는 Spring Boot의 환영 페이지 처리가 `index.html`로 forward
  - 컨트롤러가 먼저 고르고, 어느 컨트롤러에도 맞지 않는 요청만 여기로 온다. `/**`를 직접 등록하면 Boot의 기본 정적 리소스 처리는 물러난다
  - 찾은 결과를 캐시하지 않는다(`resourceChain(false)`): Spring의 캐시는 요청 경로마다 쌓이고 크기 제한이 없어, 아무 화면 주소나 계속 보내면 메모리가 늘어난다
- 운영 설정 (`application.yml`): `server.forward-headers-strategy: native` — Caddy가 HTTPS를 끝내고 http로 넘기므로 `X-Forwarded-Proto/For`로 원래 요청을 안다(`Secure` 쿠키, 리다이렉트 주소). Tomcat은 사설망·loopback에서 온 헤더만 믿으므로 **앱 포트를 밖으로 열지 않는다**
  - health: `/actuator/health`만 노출, 세부 내용 없음(`show-details: never`, 그룹 이름만 보임), `/actuator` 목록 페이지는 끔
- `deploy/compose.yaml`: Caddy(80/443만 밖으로) → 앱(포트 안 엶, health로 healthcheck) → PostgreSQL(포트 안 엶, `pg_isready`가 통과한 뒤 앱 시작). 앱 이미지는 서버에서 저장소를 받아 빌드 (레지스트리 없음)
  - `deploy/Caddyfile`: `SITE_ADDRESS`(도메인)로 Let's Encrypt 인증서를 자동으로 받고 갱신, http→https, gzip/zstd
  - 값은 `deploy/.env`(저장소에 넣지 않음, `deploy/.env.example`을 복사): `SITE_ADDRESS`, `DB_PASSWORD`. 없으면 compose가 시작하지 않고 알려 줌
  - `POSTGRES_PASSWORD`는 DB를 처음 만들 때만 쓰인다. 바꾸려면 DB 안에서 `ALTER USER`로 바꾸고 `.env`도 함께
- 배포 순서 (서버에 Docker, 도메인의 DNS가 서버를 가리키고 80/443이 열려 있어야 함): 저장소 받기 → `cp deploy/.env.example deploy/.env` 후 값 채우기 → `docker compose -f deploy/compose.yaml up -d --build` → `docker compose -f deploy/compose.yaml ps`로 app이 `healthy`인지 확인. 갱신은 `git pull` 후 같은 `up -d --build`
- 아직 정하지 않은 것: DB 백업(배포 위치가 정해진 뒤), CI에서 이미지 빌드(첫 배포 뒤)

## CI (GitHub Actions, `.github/workflows/ci.yml`)
- `main`으로 가는 PR과 `main` push(합친 결과)마다 실행. 결과는 PR 화면에 남는다. PR 전 로컬 확인(`./gradlew build`, 프론트엔드 검사)은 그대로 한다 — CI는 빠뜨림을 잡는 그물
- **backend** job: JDK 21(Temurin) → `gradle/actions/setup-gradle`(Gradle·의존성 캐시, `gradle-wrapper.jar` 체크섬 검사) → `./gradlew build`. 실패하면 `build/reports/tests/`를 artifact `backend-test-reports`로 올림(7일)
  - Testcontainers가 러너의 Docker로 PostgreSQL을 직접 띄운다. 로컬과 같은 경로로 테스트하려고 `services:`를 쓰지 않음
- **frontend** job (`frontend/`): Node `lts/*`(`frontend/CLAUDE.md`의 LTS 권장과 맞춤) → `npm ci` → `npm run test:unit -- --run` → `npm run build`(타입 검사 포함)
  - 서식·린트 **검사**는 아직 없다: 지금 `format`/`lint` 스크립트는 파일을 고친다. 프론트엔드 세션이 고치지 않는 검사 스크립트(`check:format`, `check:lint`)를 만들 때 **같은 PR에서** 워크플로에 추가한다 (자리에 TODO 주석)
- 바뀐 경로로 job을 거르지(paths filter) 않는다: 나중에 필수 검사로 걸면 건너뛴 job이 "대기 중"으로 남는다
- 권한은 `contents: read`만. 같은 PR에 새로 푸시하면 이전 실행은 취소(main은 끝까지). job마다 `timeout-minutes`(멈춘 컨테이너가 러너를 6시간 잡지 않게)
- 액션은 주 버전 태그로 고정 (`checkout@v7`, `setup-java@v6`, `setup-gradle@v6`, `setup-node@v7`, `upload-artifact@v7`)
- `main` 보호 규칙의 필수 검사로 걸지는 사용자가 정한다 (지금은 보호 규칙 없음)

## 구조
- 기본 패키지: `io.github.hwanggwiman.newsaggregator`
- **계층별 패키지 구조** (기본 패키지 아래):
  - `controller`: HTTP 요청/응답 처리 (`SourceController`, `ItemController`, `LabelController`, 공통 오류 처리 `ApiExceptionHandler`)
  - `service`: 비즈니스 로직, 트랜잭션 경계 (루트: 기사 조회 `ItemQueryService`)
    - `service/source`: 소스 관리 (`SourceService`, 서비스 예외)
    - `service/collector`: 수집 파이프라인. 단계별 하위 패키지로 나눈다
      - `model`: 단계 사이를 오가는 공통 모델 (`RawArticle`, `NormalizedArticle`)
      - `normalizer`: Normalizer 단계 (`ArticleNormalizer`, `UrlNormalizer`, `DedupKeyGenerator` 등)
      - `store`: Item 저장 단계 (`ArticleStore`, `SaveResult`)
      - `fetcher`: Fetcher 단계 (`Fetcher`, `HttpFetcher`, 리다이렉트 전 확인 `RedirectCheck`, `FetchOutcome`, `FetchResult`, `CacheValidators`, 실패 이유 문구 `RequestFailureReason`, robots.txt 확인 `RobotsPolicy`/`HttpRobotsPolicy`/`RobotsDisallowedException`, 주소 제한 `OutboundAddressPolicy`/`PublicAddressPolicy`/`GuardedRedirectInterceptor`/`BlockedAddressException`)
      - `adapter`: Adapter 단계 (`SourceAdapter`, `RssAdapter`, `HtmlAdapter`, `HtmlExtraction`, `HtmlDateTimeParser`)
      - 루트: 단계를 잇는 `SourceCollector`, `CollectResult`, 저장 없이 단계를 거치는 선택자 미리보기 `HtmlPreviewService`
      - `dispatcher`: Dispatcher 단계 (`Dispatcher`, `SourceScheduleService`, `DispatchResult`)
  - `repository`: Spring Data JPA 리포지토리. 쿼리를 직접 조립해야 하면 조각 인터페이스 + `~Impl` 구현 (`ItemListQuery`/`ItemListQueryImpl`)
  - `domain`: JPA 엔티티와 엔티티가 쓰는 값 record (`HtmlSelectors`, `CollectSettings`), 요청 검증과 엔티티가 함께 쓰는 규칙(`SourceLabels`, 제어 문자 `ControlCharacters`)
  - `dto`: 요청/응답 등 계층 간 전달 객체 (값 객체 `ItemCursor`, `SearchTerms` 포함). `dto/validation`: 직접 만든 검증 어노테이션(`@HttpUrl`, `@ItemCursorFormat`, `@SearchQueryFormat`, `@CssSelector`, `@TimeZoneId`, `@SourceLabelsFormat`, `@LabelFormat`, `@NoControlCharacters`, 클래스 수준 `@HtmlSelectorsMatchType`. 입력이 섞인 메시지는 `MessageTemplates.literal`)
  - `config`: 설정 클래스. 설정값은 `@ConfigurationProperties` record로 두고 `@ConfigurationPropertiesScan`이 등록. 화면 파일·SPA fallback은 `SpaResourceConfig`
- 마이그레이션: `src/main/resources/db/migration/V{번호}__{설명}.sql`
- 배포: `Dockerfile`, `.dockerignore`, `deploy/`(운영 compose, Caddyfile, `.env.example`). 로컬 개발 DB는 루트 `compose.yaml` (위 "배포")
- 문서: `docs/worklog.md`(작업 기록과 배운 점. 백엔드/프론트엔드 절을 각 세션이 따로 고침)
- CI 워크플로: `.github/workflows/ci.yml` (위 "CI")
- PR 템플릿: `.github/pull_request_template.md` (확인 체크리스트: rebase+빌드, worklog, `Closes #`, CLAUDE.md 반영)
- 테스트 지원: `support/TestHttpServer`(JDK 내장 HTTP 서버), `support/LockWaits`(동시성 테스트에서 잠금 대기를 `pg_stat_activity`로 확인), `support/MutableClock`(테스트에서 시각을 앞으로 넘기는 `Clock`), 테스트용 가짜 피드는 `src/test/resources/feeds/`, 가짜 HTML 페이지는 `src/test/resources/pages/` (실제 기사를 복사하지 않음. EUC-KR 파일은 실제 EUC-KR 바이트로 저장)
- 동시성 테스트는 `sleep`으로 순서를 맞추지 않는다. 한쪽 트랜잭션을 열어 둔 채 다른 쪽이 잠금을 기다리는 것을 확인(`LockWaits.awaitBlockedOnLock`)한 뒤 진행

## 프론트엔드 작업 (별도 세션)
- 프론트엔드는 별도 Claude 세션에서 작업한다. 화면 쪽 규칙과 결정은 **`frontend/CLAUDE.md`**에 적고, 이 루트 CLAUDE.md는 백엔드 세션이 관리한다
  - 이유: 두 세션이 같은 파일을 고치면 합칠 때 내용이 빠질 수 있다 (실제로 #10과 #11을 합치면서 "다음 작업 후보" 목록이 사라졌다)
- API 계약(경로, 응답 형식, 오류 형식)은 이 문서의 "API 규칙"과 각 API 설명을 기준으로 한다
- 개발 중 API 호출은 Vite 개발 프록시(`/api` → `http://localhost:8080`)로 한다. 백엔드에는 CORS 설정을 두지 않는다 (같은 출처로 보이므로 필요 없음)
- 세션끼리 작업이 겹칠 수 있으므로, PR을 만들기 전에 최신 `main`을 받아 합쳐 보고(rebase) `./gradlew build`가 통과하는지 확인한다

## 코드 작성 규칙
- DTO, 값 객체 등 불변 데이터는 Java 21 `record`로 작성한다.
- JPA 엔티티는 `record`로 만들 수 없으므로(기본 생성자와 프록시용 상속이 필요) 일반 클래스로 작성한다.
- Lombok은 사용하지 않는다. 엔티티는 `protected` 기본 생성자와 getter만 직접 작성하고, setter 대신 의미 있는 이름의 변경 메서드를 둔다.

## 브랜치 전략: GitHub Flow
- `main`은 항상 빌드와 테스트가 통과하는 상태로 유지한다.
- 작업마다 `main`에서 브랜치를 만든다. 이름은 `종류/작업내용` (예: `feat/project-setup`, `fix/url-normalizer`, `docs/readme`).
- `main`에는 직접 커밋/푸시하지 않는다. 커밋과 푸시는 항상 작업 브랜치에서 한다.
- PR은 사용자가 요청할 때만 Claude가 생성한다. 리뷰와 합치기는 사용자가 GitHub에서 한다.
- 합치는 방식은 **Squash merge** (`main` 기록을 기능 하나 = 커밋 하나로 유지).
- 합친 브랜치는 자동 삭제한다 (GitHub 저장소 설정, 적용 완료).
- `main` 보호 규칙은 지금은 두지 않는다.

## 커밋 메시지 형식: Conventional Commits (설명은 한글)
- 형식: `종류: 설명` (예: `feat: Spring Boot 프로젝트 생성 및 PostgreSQL/Flyway 연결`)
- 종류: `feat`(새 기능), `fix`(버그 수정), `refactor`(동작 변화 없는 구조 개선), `test`(테스트만), `docs`(문서), `chore`(빌드 설정, 의존성 등)
- 브랜치 이름의 앞부분도 같은 종류를 쓴다.
- Squash merge를 쓰므로 **PR 제목이 곧 `main`의 커밋 메시지**가 된다. PR 제목은 반드시 이 형식을 지킨다.
- PR 안의 개별 커밋도 같은 형식을 쓰되, 합쳐질 것이므로 엄격하지 않아도 된다.
- 커밋 메시지와 PR 본문에 `Co-Authored-By`, `Claude-Session`, `Generated with Claude Code`, 세션 링크 같은 작성자/세션 표기를 넣지 않는다.

## 규칙
- 스키마 변경은 반드시 Flyway 마이그레이션 파일로 (`ddl-auto`로 스키마 생성 금지, `validate`만 사용)
- 이미 적용된 마이그레이션 파일은 수정하지 않고 새 버전을 추가
- `CHECK` 제약조건은 결과가 **NULL이면 통과**한다(거짓일 때만 거부). NULL이 나올 수 있는 식(없는 JSON 키 등)은 `coalesce`로 감싸고, 통과하면 안 되는 값을 넣어 보는 테스트를 둔다 (V6 `source_html_item_selector_check`)
- enum으로 저장하는 컬럼은 `EnumType.STRING` + DB `CHECK` 제약조건으로 허용 값을 똑같이 맞춘다. enum 값을 바꾸면 제약조건을 바꾸는 마이그레이션도 함께 추가 (`SourceTypeConstraintTest`처럼 둘이 일치하는지 테스트로 검증)
- 큰 작업은 **코드 작성 전에 계획부터** 보여주고 확인받기
- 작업 단위는 작게, 기능 하나마다 테스트 포함
- 커밋/푸시: 작업이 끝나고 `./gradlew build`(테스트 포함)가 통과하면 작업 브랜치에 커밋하고 푸시까지 진행한다. 테스트가 실패하면 커밋하지 않고 결과를 보고한다.
- PR 생성: 별도 요청이 있을 때만
- **기록 위치** (`CLAUDE.md`와 `frontend/CLAUDE.md` 모두): 정보의 종류에 따라 한 곳에만 둔다
  - `CLAUDE.md`: **지금 맞는 것**만 — 규칙, 결정과 그 이유, 구조. 기능을 추가하면 해당 절에 결정을 적는다. "완료 목록"이나 날짜·PR별 이력은 적지 않는다 (매 세션 통째로 읽히고, 두 세션이 같은 파일을 고치면 충돌한다)
  - 이력: git 커밋과 PR 본문 / 다음 작업: GitHub Issues / 여러 PR에 걸친 배운 점·함정: `docs/worklog.md`
  - 결정이 바뀌면 `CLAUDE.md`의 옛 설명을 고친다 (덧붙이지 않음). 바뀐 경위는 PR과 worklog에
- 작업 기록: PR을 만들 때 `docs/worklog.md`의 해당 영역 표에 한 줄, 새로 배운 점이 있으면 "배운 점"에 추가한다 (같은 PR에 포함)
- 다음 작업 관리: 새 작업 후보는 이 문서에 길게 적지 않고 GitHub Issue로 만든다 (계획·배경은 이슈 본문, 라벨 `backend`/`frontend`). 이슈를 해결하는 PR 본문에는 `Closes #번호`를 넣어 합칠 때 자동으로 닫히게 한다. 이슈를 새로 만드는 것은 사용자에게 확인받은 뒤에
  - 이슈 읽기: `gh api repos/HwangGwiMan/News-Aggregator/issues/{번호} --jq '.title, .body'` (목록은 `.../issues?state=open&labels=backend`). `gh issue view`/`gh issue list`는 GraphQL을 써서 클라우드 세션에서 막힐 수 있으므로 REST(`gh api`)를 쓴다
  - `gh`가 없거나 로그인되어 있지 않으면 추측해서 진행하지 말고 사용자에게 이슈 본문을 붙여 달라고 한다
- PR 본문은 `.github/pull_request_template.md`의 제목(요약 / 변경 내용 / 테스트 / 확인)을 따르고, "확인" 체크리스트는 실제로 한 것만 체크한다

## 환경
- Windows 개발 환경 (Git, SourceTree 사용)
- 원격 저장소: https://github.com/HwangGwiMan/News-Aggregator (기본 브랜치 `main`)
