# 작업 기록

News-Aggregator에서 지금까지 한 작업과 그 과정에서 배운 점을 모아 둔다.

- **자세한 변경 내용**은 각 PR에 있다 (squash merge라 기능 하나 = PR 하나 = `main` 커밋 하나). 여기에는 요약과 핵심 결정만 둔다
- **지켜야 할 규칙·결정**은 루트 `CLAUDE.md`(백엔드)와 `frontend/CLAUDE.md`(프론트엔드)가 기준이다. 여기의 "배운 점"은 그 규칙이 **어떻게 나왔는지**를 남기는 곳이다
- **다음 작업**은 GitHub Issues로 관리한다 (라벨 `backend` / `frontend`). 아래 "다음 작업"은 요약이다
- 갱신: PR을 만들 때 그 PR에 이 문서의 해당 영역(백엔드/프론트엔드) 표에 한 줄, 새로 배운 점이 있으면 "배운 점"에 추가한다. 두 세션이 서로 다른 절을 고치게 해서 합칠 때 충돌을 줄인다

## 진행 요약

| 기간 | 내용 |
|---|---|
| 2026-12-02 | 프로젝트 생성, PostgreSQL/Flyway 연결 |
| 2026-12-03 | 수집 파이프라인 전 단계: 엔티티 → URL 정규화 → Normalizer → 저장 → Fetcher/RSS Adapter → Dispatcher → 조건부 요청 |
| 2026-12-04 | 조회 API(목록·검색), 소스 관리 API, HTML Adapter, robots.txt / 프론트엔드 시작 (목록, 소스 관리, 등록·수정 폼, 선택자 설정, 검색) |
| 2026-12-07 | 수집기 외부 요청 주소 제한 (SSRF 방어), HTML 선택자 미리보기 API, HTML 상대 링크를 리다이렉트 뒤 주소 기준으로, 리다이렉트된 주소의 robots.txt 확인, 수집 실패 메시지 정리 |

## 백엔드

| PR | 기능 | 핵심 결정 |
|---|---|---|
| #1 | 프로젝트 생성, PostgreSQL/Flyway 연결 | Flyway(SQL 기반, 단일 DB에 충분), `ddl-auto`는 `validate`만 |
| #2 | `Source`/`Item` 엔티티, V1 | `Item → Source` 단방향 LAZY, 시각은 `timestamptz` + `Instant` |
| #4 | URL 정규화, 중복 판별 키 | 중복 판별은 전역(`dedup_key` = 정규화 URL의 SHA-256). 링크는 원본 URL을 씀 |
| #5 | 공통 모델, Normalizer | 저장할 수 없는 기사는 `InvalidArticleException` 하나로 모아 파이프라인이 그 기사만 건너뜀 |
| #6 | Item 저장 | `INSERT ... ON CONFLICT DO NOTHING`으로 판정과 저장을 한 문장에. 소스 한 번 수집분 = 한 트랜잭션 |
| #7 | Fetcher, RSS Adapter, `SourceCollector` | 본문은 바이트로 넘기고 인코딩은 Adapter가 판단. 전체에 트랜잭션을 걸지 않음(HTTP 동안 DB 연결을 잡지 않게) |
| #8 | Dispatcher (자동 수집) | `next_fetch_at` 저장 + `FOR UPDATE SKIP LOCKED` 선점, 실패 시 지수 백오프(최대 24시간) |
| #9 | 조건부 요청 (ETag/If-Modified-Since) | 받은 문자열 그대로 저장·전송. 값 갱신은 기사 저장이 커밋된 **뒤** |
| #10 | 기사 목록 API | 표시 시각(생성 컬럼 `STORED`) 최신순, keyset 페이지 나누기, 조건이 있을 때만 where 절 |
| #11 | 소스 관리 API | ProblemDetail 오류 형식, PATCH는 보낸 필드만, 동시 수정은 `FOR UPDATE`로 lost update 방지 |
| #15 | 목록 요청 검증 통일 | 쿼리 파라미터도 `@Valid @ModelAttribute` record로 받아 오류 형식을 하나로 |
| #17 | 기사 검색 | 부분 일치(`ilike`) + `pg_trgm` GIN. 한국어 분석기가 없어 전문 검색은 쓰지 않음 |
| #19 | HTML Adapter | 소스별 CSS 선택자를 `jsonb` 한 컬럼에. 맞는 요소가 0개면 소스 실패(사이트 구조 변경 감지) |
| #21 | robots.txt 확인 | HTML 소스만, RFC 9309 상태 코드 처리, crawler-commons, 출처별 24시간 캐시 |
| #35 | 한글 도메인 소스 URL 등록 (#27) | 호스트만 punycode로 바꿔 저장. 검증·중복 비교·저장이 모두 바꾼 값 기준 |
| #37 | 수집기 외부 요청 주소 제한, SSRF 방어 (#24) | 풀린 주소 중 하나라도 내부면 거부. 리다이렉트는 HttpClient 대신 인터셉터가 따라가며 매번 검사 |
| #40 | HTML 선택자 미리보기 API (#25) | 수집과 같은 단계를 거치고 저장만 안 함(보이는 것 = 저장될 것). 입력을 고쳐야 하면 422(내부 주소 포함), 상대 사이트 실패는 502 |
| #42 | 미리보기 오류 응답 다듬기 (#41) | 예외 메시지에 풀린 주소를 넣지 않음(만드는 곳에서 빼고 로그로). robots.txt를 못 가져오면 수집기는 금지, 미리보기는 502 |
| #44 | HTML 상대 링크를 리다이렉트 뒤 주소 기준으로 (#38) | 인터셉터가 최종 주소를 요청 속성으로 넘김. 영구 이동이어도 소스 URL은 자동으로 바꾸지 않고 미리보기 `finalUrl`로 알림 |
| #46 | 리다이렉트된 주소의 robots.txt 확인 (#45) | 확인을 빈 대신 요청마다 콜백(`RedirectCheck`)으로 넘겨 순환 의존 없이. 주소 검사 → robots.txt 순, 첫 주소는 지금처럼 Fetcher 전에 |
| #47 | 수집 실패 메시지 정리 (#43) | 원인 예외의 메시지 대신 **종류**로 짧은 한국어 이유를 정함(Fetcher·robots.txt 공용 `RequestFailureReason`). 리다이렉트된 곳에서 막히면 그 사실과 옮겨 간 주소를 넣음(`checkRedirect`) |
| #51 | `last_error`에 예상 못 한 오류의 내부 메시지를 넣지 않기 (#48) | 예상한 실패 3종만 메시지를 그대로 쓰는 허용 목록, 나머지는 고정 문구 + 서버 로그 ERROR(스택). 클래스 이름은 빼고, Adapter가 없는 유형도 `AdapterException`으로 |
| #50 | HTML을 한 번 더 이스케이프한 피드 정리 (#49) | 원문에 진짜 태그가 없고 한 번 푼 글이 HTML 모양(닫는 태그·속성 있는 태그)일 때만 한 번 더 풂. 소스별 설정 없이 자동으로 |

## 프론트엔드

| PR | 기능 | 핵심 결정 |
|---|---|---|
| #14 | 기사 목록 뷰어 1단계 (Vue 3 + Vite) | 같은 저장소 `frontend/`, Vite 프록시(백엔드 CORS 없음), "더 보기" 버튼, 다크 모드 |
| #16 | Vue Router, 소스 필터를 주소에 유지, 소스 관리 화면 | 주소(`?sourceId=`)가 상태의 기준. `createWebHistory`라 배포 때 SPA fallback 필요 |
| #18 | 소스 켜기/끄기, 지금 수집 | 서버 응답으로만 화면 갱신(낙관적 갱신 없음), 행마다 따로 진행 상태 |
| #20 | 소스 등록/수정 폼 | 별도 화면(모달 아님), 바뀐 필드만 PATCH, 서버 오류는 해당 칸에 + 첫 칸으로 포커스 |
| #22 | HTML 소스 선택자 설정 화면 | 선택자 문법은 서버(jsoup)가 판단(브라우저 CSS와 다름), 바뀌면 설정 전체를 보냄 |
| #23 | 기사 검색 화면 | 검색어도 주소(`?q=`)에, 보내기 전 한도 확인, 강조는 HTML 문자열 없이 조각으로 |

## 문서·설정

| PR | 내용 |
|---|---|
| #3 | 커밋 메시지·PR 본문에 작성자/세션 표기를 넣지 않는 규칙 |
| #12 | #10/#11 병합 후 문서와 설정 정리 (병합 중 빠진 "다음 작업 후보" 복구) |
| #13 | 프론트엔드 세션용 `frontend/CLAUDE.md` 분리 |
| #29 | 작업 기록(`docs/worklog.md`), 다음 작업을 이슈(#24~#28)로 관리, PR 템플릿 |
| #39 | `CLAUDE.md`의 "완료" 목록을 없애고 기록 위치 규칙 추가 (지금 맞는 것은 `CLAUDE.md`, 이력은 git·PR) |

## 배운 점·함정

### DB / JPA
- **`CHECK` 제약조건은 결과가 NULL이면 통과한다.** 없는 JSON 키를 검사하는 식이 NULL이 되어 `itemSelector` 없는 설정이 들어갔다. `coalesce`로 감싸고, 통과하면 안 되는 값을 넣어 보는 테스트를 둔다 (#19)
- **PostgreSQL 18은 생성 컬럼 기본이 `VIRTUAL`이고, VIRTUAL에는 인덱스를 못 건다.** 정렬용 `display_at`은 `STORED`를 명시했다 (#10)
- **trigram 인덱스는 2글자 이하 검색어에 쓰이지 않는다** (trigram이 안 나옴). 20만 건에서 약 70ms로 받아들이고, 느려지면 `pg_bigm` 검토. 또 `lower(x) like`는 인덱스를 못 쓰고 `ilike`를 써야 한다 (#17)
- **"조회 후 저장"은 동시 실행에 안전하지 않고, "저장 후 예외 무시"는 JPA에서 트랜잭션 전체가 롤백 대상이 된다.** `ON CONFLICT DO NOTHING` 한 문장이 답 (#6)
- 네이티브 쿼리는 JPA Auditing을 거치지 않는다 → `created_at`/`updated_at`을 직접 넣음 (#6)
- **Hibernate는 바뀐 컬럼만이 아니라 모든 컬럼을 UPDATE한다.** 잠그지 않으면 나중 커밋이 먼저 커밋한 변경을 덮는다(lost update) → 고치는 트랜잭션은 모두 `FOR UPDATE`로 읽음 (#11)
- `IDENTITY` 키는 `save()` 순간 INSERT가 나간다. unique 위반을 409로 바꾸려면 서비스 안에서 save/flush 해야 예외를 잡을 수 있다 (#11)
- offset 페이지 나누기는 새 글이 맨 위에 들어오면 중복·누락이 생긴다 → keyset. 같은 시각이 흔하므로 `id`를 함께 정렬 키로 (#10)
- `(:p is null or col = :p)`처럼 조건을 합치면 범용 실행 계획에서 인덱스 조건을 못 쓴다 → 조건이 있을 때만 where 절을 붙임 (#10)
- `Instant.now()`는 환경에 따라 나노초까지 나오는데 `timestamptz`는 마이크로초까지라, 저장 직후 응답과 다시 읽은 값이 달라진다 → `Clock` 빈을 마이크로초 단위로
- 같은 클래스 안에서 `@Transactional` 메서드를 부르면 프록시를 거치지 않아 트랜잭션이 안 걸린다 → 트랜잭션 메서드는 별도 빈에 (#8)

### 수집 / HTTP
- HTTP 응답을 기다리는 동안 DB 연결·행 잠금을 잡고 있지 않도록 트랜잭션을 짧게 나눈다 (선점 / 저장 / 결과 기록) (#7, #8)
- 조건부 요청 값을 기사 저장보다 먼저 갱신하면, 저장이 실패했을 때 다음 요청이 304를 받아 기사를 영영 놓친다. 반대 순서의 최악은 한 번 더 받는 것(중복은 걸러짐) (#9)
- **HTML을 한 번 더 이스케이프해서 보내는 피드가 있다** (CDATA 안에 `&lt;p&gt;`). 한 번만 풀면 화면에 `<p style="…">`와 `&nbsp;`가 글자로 보인다. `&nbsp;`가 글자 그대로 보이면 이중 이스케이프를 의심. 또 ROME은 CDATA 안의 `&lt;`를 숫자 엔티티(`&#60;`)로 넘긴다 → 정리 규칙만이 아니라 Adapter → Normalizer 경로 전체로 테스트 (#49)
- ROME은 XXE 방지로 DOCTYPE을 거부한다 → DOCTYPE이 있는 옛 RSS 0.91은 읽지 못함 (#7)
- HTML에서 제목을 `text()`로 꺼내면 글자 `&lt;b&gt;`가 태그로 오인되어 지워진다 → 내부 HTML을 넘기고 Normalizer가 한 번만 정리 (#19)
- 사이트 구조가 바뀌어 선택자가 아무것도 못 찾는 것은 "기사 0개 성공"이 아니라 실패로 기록해야 알아챌 수 있다 (#19)
- robots.txt: 4xx는 "없음 = 전부 허용", 429·5xx·연결 실패는 "전부 금지"(RFC 9309). crawler-commons는 이름을 소문자로만 받는다 (#21)
- **HttpClient가 리다이렉트를 알아서 따라가면, 요청 전 주소 검사는 첫 주소만 본다.** 공개 사이트가 `Location: http://127.0.0.1/`로 보내면 그대로 내부로 간다 → `Redirect.NEVER` + 인터셉터가 한 단계씩 검사하며 따라감 (#37)
- **JDK는 `2130706433`, `127.1`을 127.0.0.1로 읽고, `0177.0.0.1`은 8진수가 아니라 10진수 177.0.0.1로 읽는다** (브라우저·curl과 다름). 주소 검사를 문자열 패턴으로 하면 실제 연결과 판단이 갈린다 → 연결과 같은 해석기(`InetAddress.getAllByName`)로 풀어서 판단 (#37)
- 변형 검사(방어 코드를 빼고 테스트가 실패하는지 보기)로 JDK 리다이렉트 동작이 예상과 다름을 발견했다: 6번 넘게 따라가고, `Location` 없는 3xx는 예외를 던진다. "JDK와 같다"고 적은 주석을 바로잡고 robots.txt 처리를 문서화한 규칙에 맞춤 (#37)
- CORS는 **브라우저**가 지키는 규칙이라 SSRF와 관계없다. 공격자는 `curl`로 바로 소스를 등록할 수 있으므로, 막을 곳은 서버가 **보내는** 요청이다 (#37)
- **예외 메시지는 여러 겹으로 감싸져 결국 API 응답·`last_error`로 나간다.** 내부 주소 차단 메시지의 풀린 주소(`db.internal → 10.0.0.5`)가 미리보기 `detail`로 나가 인증 없는 내부 DNS 조회 통로가 됐다. 메시지는 Fetcher·robots.txt(RestClient 예외 메시지 안) 두 경로로 퍼지므로, 응답 직전이 아니라 **처음 만드는 곳에서** 빼고 진단 정보는 로그로 (#42)
- **Spring DB 예외(`DataIntegrityViolationException` 등)의 메시지에는 실행한 SQL(두 번), 제약조건 이름, 넣으려던 행 전체가 들어간다** (실제로 확인). "어떤 예외든 메시지를 기록"하는 곳이 화면·API로 이어지면 그대로 나간다 → 사용자용 메시지라고 정한 예외만 허용 목록으로 통과시키고 나머지는 고정 문구 + 서버 로그 (#48)
- RFC 9309의 "robots.txt를 가져올 수 없음 = 전부 금지"는 수집기의 판단이고, 사용자에게는 "입력을 고쳐라"(422)가 아니라 "상대 서버 문제"(502)다. 같은 예외에 이유 플래그(`isUnavailable()`)를 두고 보여 주는 쪽만 나눔 (#42)
- **RestClient `exchange`가 받는 응답은 Spring이 한 번 더 감싼 것이라 인터셉터가 돌려준 응답 객체를 꺼낼 수 없다.** 인터셉터가 알게 된 것(리다이렉트 뒤 최종 주소)은 **요청 속성**으로 넘긴다: 인터셉터가 받은 요청과 `exchange`의 요청이 같은 객체라 속성 맵도 같다 (Spring 7.1 `DefaultRestClient`·`InterceptingClientHttpRequest` 소스로 확인) (#44)
- **빈 순환(A가 B를 쓰는데 B를 만들 때 A가 필요)은 늦게 꺼내기(`ObjectProvider`)보다 요청마다 넘길 수 있는지 먼저 본다.** robots.txt 확인을 인터셉터 빈에 넣는 대신 Fetcher 인자(`RedirectCheck`)로 넘기니 순환이 없어지고, robots.txt 요청 자신은 확인 없이 보내 무한 확인도 저절로 막혔다 (#46)
- **JDK `ConnectException`은 메시지가 null이다.** `"요청 실패: " + e.getMessage()`로 이어 붙이던 메시지가 연결 거부 때 `...: null`로 끝났다. 예외 메시지를 사용자 문구로 쓰지 말고 원인 예외의 **종류**로 문구를 정한다. DNS 실패는 누가 푸느냐에 따라 `UnknownHostException`(우리 주소 검사)이거나 `ConnectException ← UnresolvedAddressException`(HttpClient)이라 연결 실패보다 먼저 본다 (#43)
- **본문을 읽는 도중의 읽기 타임아웃은 원인 예외로 알아볼 수 없다.** Spring의 JDK 요청 팩토리는 시간이 지나면 본문 스트림을 닫아 버려서 `IOException("closed")`만 남는다(헤더 전의 타임아웃은 `HttpTimeoutException`). 계획 단계에서는 둘 다 "응답 시간 초과"로 나올 줄 알았는데 테스트로 확인해 보니 달랐다 → 본문을 읽는 곳에서 직접 "받는 중 끊김"으로 감쌈 (#43)
- RestClient는 인터셉터가 던진 `IOException`만 `ResourceAccessException`으로 감싸고 그 밖의 예외는 그대로 던진다 (Spring 7.1 `DefaultRestClient`). 인터셉터에서 던진 `RobotsDisallowedException`이 Fetcher의 `catch (RestClientException)`에 걸리지 않고 받는 쪽까지 그대로 간다 (#46)
- **Java `URI`는 한글 호스트를 예외 없이 받아들이고 `getHost()`만 `null`을 돌려준다** (호스트 대신 registry authority로 해석). "호스트가 없다"로 판단해 한글 도메인이 400이 됐다 → 호스트만 `IDN.toASCII`로 바꾼 뒤 판단·저장 (#35)

### Spring / API
- **HTTP 422의 이름은 RFC 9110에서 "Unprocessable Content"로 바뀌었다** (예전 RFC 4918은 "Unprocessable Entity"). Spring 7은 `HttpStatus.UNPROCESSABLE_CONTENT`를 쓴다 (#40)
- 같은 예외라도 원인에 따라 상태 코드가 달라야 할 수 있다: 내부 주소라 막힌 `FetchException`은 상대 사이트 실패(502)가 아니라 입력을 고쳐야 하는 경우(422). 예외 클래스를 늘리지 않고 원인 체인을 보는 메서드(`isBlockedAddress()`)로 나눔 (#40)
- `@RequestParam`에 제약을 직접 달면 범위 오류·타입 오류가 서로 다른 예외로 갈라진다 → record + `@Valid @ModelAttribute`로 하나의 `errors` 형식. record는 생성자로 받으므로 타입 변환 실패가 있으면 나머지 검증은 실행되지 않는다 (#15)
- 두 필드를 함께 봐야 하는 검증은 클래스 수준 제약으로 하고 `addPropertyNode("html")`로 오류를 필드에 붙이면 `errors` 형식을 유지할 수 있다 (#19)
- Hibernate 7.4는 `@JdbcTypeCode(SqlTypes.JSON)` 필드를 Jackson 3로 변환한다 → record를 `jsonb`에 그대로 저장 (#19)

### 테스트
- 동시성 테스트를 `sleep`으로 맞추면 가끔 실패한다 → 한쪽 트랜잭션을 연 채 다른 쪽이 잠금을 기다리는 것을 `pg_stat_activity`로 확인(`LockWaits`)한 뒤 진행
- **변형 검사**: 핵심 코드를 일부러 틀리게 바꿔 테스트가 실패하는지 본다. 통과하면 그 테스트는 아무것도 지키지 않는 것 (#19, #21)
- "메시지에 풀린 주소가 없다"를 확인할 때 테스트 서버 주소(`127.0.0.1`)를 그대로 쓰면 호스트와 풀린 주소가 같아 확인이 안 된다 → 호스트를 `localhost`로 바꿔 요청 (#42)
- `MockMvcTester`의 `.uri("...?q=a%20b")`는 `%20`을 한 번 더 인코딩한다 → `.param("q", ...)` 사용 (#17)
- 메모리 캐시가 있는 빈은 통합 테스트 사이에 상태가 남는다. 테스트 서버 포트가 재사용될 수 있어 `@AfterEach`에서 비움 (#21)

### 프론트엔드
- 수집한 외부 글은 `{{ }}`로만 출력하고 `v-html`은 금지. 검색어 강조도 HTML 문자열을 만들지 않고 글을 조각으로 나눠 맞은 조각만 `<mark>`로 감쌌다 (#23)
- Vue는 `:href` 값을 걸러 주지 않는다 → `javascript:` 등을 막는 `safeHttpUrl`
- 자바스크립트 `length`·`maxlength`는 UTF-16 단위라 이모지를 2로 센다. 서버(Java 코드 포인트)와 한도를 맞추려면 `[...text].length` (#23)
- 주소 정리(잘못된 `sourceId`, 검색어)를 따로 `replace`하면 둘 다 같은 옛 주소에서 시작해 한쪽 수정이 덮인다 → 한 번에 (#23)
- 저장 결과 안내를 주소나 `history.state`에 넣으면 새로 고침·뒤로 가기 때 다시 뜬다 → 모듈 변수로 한 번만 (#20)
- `aria-live` 영역은 내용과 함께 생기면 화면 낭독기가 읽지 않을 수 있다 → 영역은 늘 두고 내용만 바꿈
- npm 10.9에서 lockfile 없이 처음 설치할 때 npm 자체 오류(`edgesOut`)가 났다 → 의존성 추가·갱신은 npm 11 이상

### 작업 방식
- 두 세션이 같은 파일(루트 `CLAUDE.md`)을 고치면 합칠 때 내용이 빠질 수 있다. 실제로 #10/#11 병합에서 "다음 작업 후보"가 사라졌다 → 프론트엔드 문서 분리(#13), 다음 작업은 이슈로, 이 문서는 영역별 절로 나눔
- 세션끼리 작업이 겹치므로 PR 전에 최신 `main`으로 rebase하고 빌드를 다시 돌린다
- `CLAUDE.md`에 "완료 목록"을 두면 매 PR마다 늘어나고, 아래 절의 결정 설명과 겹치며, 두 세션이 같은 곳을 고치게 된다 → `CLAUDE.md`는 지금 맞는 것만, 이력은 git·PR, 다음 작업은 이슈로 나눔 (#39)

## 다음 작업

| 이슈 | 영역 | 내용 | 순서 |
|---|---|---|---|
| #26 | frontend | HTML 선택자 미리보기 화면 | API 준비됨 (#40, #42, 리다이렉트 안내용 `finalUrl`은 #44) |
| #43 | backend | 수집 실패 메시지 정리 (RestClient 문구·중복 URL 제거) | 다음 백엔드 작업 |
| #30 | backend, frontend | CI 도입 | 프론트엔드 검사용 스크립트 먼저 |
| #34 | backend | 오래된 기사 보관 방침 | 방침 결정 |
| #28 | backend, frontend | 운영 준비: 배포 방식, SPA fallback, API 인증 결정 | 함께 결정 |
