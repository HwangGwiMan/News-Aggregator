# News-Aggregator 프론트엔드

수집한 기사를 보여 주는 화면(Vue 3). 이 파일은 **프론트엔드 세션**이 관리한다.
루트 `CLAUDE.md`(백엔드 세션 관리)의 공통 규칙(학습 목적 설명, 브랜치 전략, 커밋 메시지, "큰 작업은 계획부터")은 그대로 따르고,
여기에는 화면 쪽 규칙과 결정만 적는다.

## 백엔드와의 경계
- 프론트 세션은 **`frontend/` 아래만** 고친다. 루트 `CLAUDE.md`, `src/`, `build.gradle.kts`, 루트 `.gitignore` 등은 고치지 않는다
  - 이유: 두 세션이 같은 파일을 고치면 합칠 때 내용이 빠질 수 있다 (루트 CLAUDE.md "프론트엔드 작업" 참고)
  - 무시할 파일(`node_modules`, `dist` 등)은 `frontend/.gitignore`에 둔다
- API 계약의 기준은 루트 `CLAUDE.md`의 "API 규칙"과 각 API 설명이다. 세부 필드는 백엔드 `dto`의 record(`src/main/java/.../dto/`)를 **읽어서** 확인한다
- API를 바꾸거나 새로 만들어야 하면 직접 고치지 않고, 사용자에게 백엔드 세션 요청으로 정리해 전달한다 (경로, 파라미터, 응답 예시, 필요한 이유)
- 백엔드에 CORS 설정은 두지 않는다. 개발 중에는 Vite 개발 프록시가 `/api`를 `http://localhost:8080`으로 넘긴다 (브라우저에는 같은 출처로 보임)

## 기술 스택
- Vue 3 (Composition API, `<script setup>`) + Vite. 프로젝트는 `create-vue`로 만든다
- TypeScript: API 응답 타입을 백엔드 dto와 맞춰 두면, 필드 이름을 틀리거나 null 처리를 빠뜨린 것을 컴파일 단계에서 잡는다
- 테스트: Vitest + Vue Test Utils (jsdom), 실제 브라우저 테스트는 Playwright (`e2e/`, #33. 나누는 기준은 아래 "테스트")
- 코드 검사: ESLint + Prettier (`create-vue` 기본 설정)
- 라우터: Vue Router (`createWebHistory`, 주소에 `#`이 없는 방식). 화면이 기사 목록과 소스 관리 둘이 되어 도입
  - 이 방식은 `/sources`를 새로 고치면 서버가 그 경로로 `index.html`을 돌려줘야 한다(SPA fallback). 개발 서버(Vite)는 자동으로 하고, 배포 이미지에서는 Spring이 한다(루트 `CLAUDE.md` "배포", `SpaResourceConfig`)
  - vue-router 5가 선택 의존성으로 적어 둔 `pinia`/`@pinia/colada`는 설치하지 않는다 (쓰지 않음)
- 패키지 관리: npm. `package-lock.json`을 커밋하고, 설치는 `npm ci`로 해서 모두 같은 버전을 쓴다
- Node.js: LTS 권장 (지금 26). 최소 버전은 `package.json`의 `engines` (`create-vue` 기본값)
  - Node 타입(`@types/node`)과 `tsconfig.node.json`의 `@tsconfig/nodeNN`은 **권장 LTS에 맞춘다** (#78). Node에서 도는 것은 설정 파일(`vite.config.ts` 등)뿐이고 CI·배포 이미지가 LTS로 빌드하기 때문. `engines`는 도구들이 요구하는 최소라 따로 둔다
  - LTS가 바뀌면 둘을 함께 올린다. `@tsconfig/nodeNN`은 버전마다 패키지 이름이 달라(`node24` → `node26`) Dependabot이 제안하지 않으므로 `@types/node` 메이저 PR을 받을 때 같이 바꾼다
  - npm 10.9(Node 22 기본)에서는 lockfile 없이 처음 설치할 때 npm 자체 오류(`Cannot read properties of null (reading 'edgesOut')`)가 난 적이 있다. lockfile이 있는 `npm ci`는 문제없다. 의존성을 추가·갱신할 때는 npm 11 이상을 쓴다
- 처음에는 넣지 않는 것 (필요해지면 그때 결정):
  - Pinia: 여러 화면이 함께 쓰는 상태는 로그인 상태 하나뿐이라 모듈 변수(`composables/auth.ts`, `flash.ts`와 같은 방식)로 충분. 그 밖은 컴포저블(`useXxx`)
  - axios: `fetch`로 충분하다. 공통 처리는 `src/api/client.ts` 한 곳에 둔다
  - UI 라이브러리/CSS 프레임워크: 화면이 작아서 컴포넌트별 `<style scoped>`로 시작

## API 사용 규칙
- 호출은 모두 `src/api/`를 거친다. 컴포넌트에서 `fetch`를 직접 부르지 않는다 (오류 처리와 타입을 한 곳에서 관리)
- 응답 타입(`src/api/types.ts`)은 백엔드 dto와 이름·필드를 맞춘다 (`ItemResponse`, `ItemPageResponse`, `SourceResponse`, `HtmlSelectors` 등). null이 올 수 있는 필드는 `| null`로 적는다
  - 백엔드가 dto를 바꾸면(예: #19의 `SourceResponse.html`) 화면에서 쓰지 않더라도 타입을 맞춰 둔다
- 시각은 UTC ISO-8601 문자열로 온다. 화면에 보일 때만 브라우저 시간대로 바꾼다 (`Intl.DateTimeFormat`)
- 오류 응답은 모두 ProblemDetail(`application/problem+json`): `title`, `status`, `detail`, 검증 실패면 `errors: [{field, message}]`
  - `client.ts`가 2xx가 아닌 응답을 `ApiError`(status, problem, errors)로 바꿔 던진다. 화면은 메시지(`detail`)를 보여 준다 (`describeError`)
  - 검증 실패는 `detail`이 "입력값이 올바르지 않습니다"뿐이라, `describeError`는 `errors`가 있으면 `(필드: 메시지, ...)`를 덧붙인다. 입력 폼에서는 필드 옆에 따로 보여 준다
  - 응답을 못 받으면(네트워크 끊김) `NetworkError`. 본문 없는 502/503/504도 앞단 프록시(개발 중에는 Vite)가 백엔드에 닿지 못한 것이므로 "서버에 연결할 수 없음"으로 안내한다
  - 예상하지 못한 오류(코드 버그 등)는 내부 메시지를 화면에 그대로 보여 주지 않는다
  - 취소한 요청(AbortController)은 오류가 아니므로 보여 주지 않는다
- 기사 목록 (`GET /api/items?sourceId=&q=&label=&bookmarked=&cursor=&size=`):
  - `nextCursor`는 **열어 보지 않는 값**이다. 받은 그대로 다음 요청의 `cursor`로 보낸다. `null`이면 마지막 페이지
  - 정렬은 서버가 정한다 (표시 시각 최신순). 화면에서 다시 정렬하지 않는다
  - 같은 기사가 두 번 오지 않는 것이 keyset 페이지 나누기의 약속이지만, 화면은 `id`로 한 번 더 걸러 혹시 겹쳐도 깨지지 않게 한다
  - 다음 페이지는 **"더 보기" 버튼**으로 불러온다 (구현·테스트가 단순하고 키보드로도 쓸 수 있다. 스크롤 끝 자동 불러오기는 필요하면 버튼 위에 덧붙인다)
  - 필터를 바꾸면 진행 중인 요청을 취소하고 첫 페이지부터 다시 불러온다. 늦게 도착한 이전 응답은 버린다 (`useItems`)
    - 조건은 `ItemFilter { sourceId, q, label, bookmarked }` 하나로 받고 **값이 같으면** 다시 불러오지 않는다 (조건 객체는 주소가 바뀔 때마다 새로 만들어지므로)
    - 조건이 `null`이면 요청하지 않고 목록을 비운다 (화면이 "보내 봐야 실패"라고 판단한 경우. 예: 한도를 넘은 검색어)
  - 새 기사 확인(#32)은 같은 조건에 `size=1`로 맨 위 한 건만 받는다. 정렬은 서버 순서(표시 시각 최신순, 같으면 `id` 큰 것 먼저)를 `utils/itemOrder.ts`의 `compareItemOrder`로 비교한다
    - 시각은 **마이크로초까지** 비교한다: 서버 시각은 마이크로초 단위인데 `Date`는 밀리초까지만 읽어 1ms 안의 두 시각을 같다고 본다. 소수 자릿수가 달라도(Java `Instant`는 끝의 0을 줄임) 같은 값으로 읽는다
- 검색 `q` (#17): 검색은 "조건이 하나 더 붙은 목록"이라 정렬·keyset·응답 형식이 같다 (관련도순 아님, 전체 개수 없음)
  - 서버는 유니코드 공백으로 단어를 나누고 중복을 뺀 뒤, 모든 단어가 제목이나 요약에 든 기사를 찾는다 (부분 일치, 대소문자 무시 `ilike`)
  - 한도: 공백을 하나로 줄인 뒤 100자(문자 수), 5단어. 넘으면 400(`errors`에 `q`). 화면은 같은 규칙(`utils/searchQuery.ts`)으로 **보내기 전에** 막는다
    - 공백은 `/\p{White_Space}+/u`(Java `\p{IsWhite_Space}`와 같은 집합), 길이는 코드 포인트(`[...text].length`). `maxlength`·`length`는 UTF-16 단위라 이모지를 2로 센다
  - 2글자 이하 검색어는 서버가 인덱스를 못 쓰고 전체를 읽는다 (백엔드 메모). 그래서 입력할 때마다 검색하지 않는다
  - 단어에 제어 문자(`\p{Cc}`)가 있으면 400. 화면도 같은 규칙으로 보내기 전에 막는다(주소로 들어온 `?q=%00` 등)
- 소스 라벨 (#54, API는 루트 `CLAUDE.md` "소스 관리"의 라벨): 사용자가 소스에 붙이는 주제 이름. 기사는 소스를 통해 라벨을 따라간다
  - `SourceResponse.labels`는 이름순, 없으면 `[]`. 등록 `labels`는 선택, **수정(PATCH) `labels`는 전체를 바꾼다**(빠짐 = 그대로, `[]` = 모두 지움). 화면은 바뀌었을 때만 보낸다(순서·공백은 보지 않음, `sameLabels`)
  - 규칙(`utils/labels.ts`, 서버 `SourceLabels`와 같음): 유니코드 공백을 하나로 줄이고 앞뒤를 지운 뒤 1~30자(코드 포인트), 소스당 10개(같은 이름은 하나로), 제어 문자 금지, **대소문자 구분**. 어기면 400(`errors`에 `labels`)
    - 앞뒤 지우기에 `trim()`을 쓰지 않는다: U+FEFF처럼 유니코드 공백이 아닌 글자도 지워 서버와 결과가 달라진다
  - 라벨 목록 `GET /api/labels` → `[{name, sourceCount}]` 이름순, 꺼진 소스도 센다. 폼의 입력 제안과 기사 목록의 필터 칩에 쓴다(`useLabels`). 못 불러와도 본 기능(저장, 목록)은 그대로
  - 기사 목록 `?label=`: 하나만 받는다. 서버도 같이 정리하고, 비면 조건 없음, 31자 이상·제어 문자는 400(`errors`에 `label`). 없는 라벨은 빈 목록
  - 기사 응답에는 라벨이 없다: 화면이 이미 불러오는 소스 목록으로 소스 id → 라벨을 잇는다. 같은 기사를 두 소스가 가져오면 먼저 저장한 소스의 라벨만 따라간다(중복 판별이 전역)
- 기사 즐겨찾기 (#94, API는 루트 `CLAUDE.md` "기사 즐겨찾기"): `PUT`(넣기)·`DELETE`(빼기) `/api/items/{id}/bookmark` → 둘 다 `204`. **멱등**(이미 그 상태여도 204), 없는 기사는 `404`
  - `ItemResponse.bookmarked`(기사마다 다른 값이라 응답에 실림). 기사 목록 `bookmarked=true`면 즐겨찾기한 기사만(다른 조건과 AND, 정렬·커서는 목록과 같음. 즐겨찾기한 순서가 아님). 화면은 켰을 때만 `true`를 보내고 끄면 보내지 않는다
- 소스 필터 목록은 `GET /api/sources`. 이름순이고 꺼진 소스도 "(꺼짐)"을 붙여 보여 준다 (그동안 수집한 기사가 있으므로)
  - 소스 목록을 못 불러와도 기사 목록("전체")은 그대로 보여 준다
  - 목록에 없는 소스가 선택돼 있으면(주소로 들어온 없는 id) "소스 #id"로 보여 준다. 선택이 말없이 "전체"로 바뀌어 보이지 않게
- 상태를 바꾸는 요청은 `client.ts`의 `sendJson(method, path, body?)`. 오류 처리는 `getJson`과 같다(공통 `request`)
  - 본문이 있을 때만 `Content-Type: application/json`을 붙인다 (`fetch-now`처럼 본문 없는 POST에는 붙이지 않음)
  - CSRF 토큰을 붙인다 (아래 "로그인과 CSRF"). 응답이 `204`면 본문을 읽지 않고 `undefined`
  - 파일 바이트를 그대로 보내는 요청은 `sendBlob(method, path, blob)`(#104): `Content-Type`을 붙이지 않고 CSRF·401·재시도는 `sendJson`과 같다(공통 `sendWithCsrf`). 파일을 받는 요청은 `getBlob(path)` → `{blob, headers}`(오류 처리는 `getJson`과 같고 본문을 JSON으로 읽지 않음)
- 로그인과 CSRF (#62, API 계약은 루트 `CLAUDE.md` "API 인증"): 쓰는 사람은 한 명, 세션 쿠키 로그인
  - 로그인 안 하면 로그인·로그아웃 말고 모든 API가 `401`. 화면 파일은 로그인 없이 받으므로 로그인 화면은 앱 안에 있다
  - 로그인 상태(`composables/auth.ts`): 확인 전(`unknown`) / 로그인함(`authenticated`, 아이디) / 로그인 안 함(`anonymous`)
    - `ensureAuthChecked()`가 처음 한 번 `GET /api/auth/me`로 확인한다. 동시에 불러도 요청은 하나. 401이 아닌 이유로 실패하면(서버 꺼짐) `unknown`으로 두고 다음 화면 이동 때 다시 묻는다. 그동안 화면은 열리고 각 화면이 자기 오류("서버에 연결할 수 없음, 다시 시도")를 보여 준다
    - 아이디는 `me`가 주는 값(서버 설정에 적은 그대로)을 보여 준다. 로그인은 대소문자를 구분하지 않아 입력값과 다를 수 있다
  - **CSRF**: 바꾸는 요청(`sendJson`, 로그인·로그아웃 포함)에 `XSRF-TOKEN` 쿠키 값을 `X-XSRF-TOKEN` 헤더로. 로그인·로그아웃하면 서버가 토큰을 바꾸므로 **저장하지 않고 요청마다 쿠키에서 읽는다**(`readCsrfToken`)
    - 쿠키는 어느 API 응답에서든 없으면 내려온다. 앱은 시작할 때 `me`를 부르므로 보통은 이미 있다
    - `403`인데 그 응답으로 토큰 쿠키가 새로 생겼으면(보낸 값과 다름) **한 번만** 새 토큰으로 다시 보낸다. 앱을 열 때 서버가 꺼져 있어 쿠키 없이 로그인하는 경우 등. 서버는 CSRF를 먼저 확인하고 거절하므로 첫 요청은 처리되지 않았다(두 번 처리될 걱정 없음). 토큰이 그대로인 403은 다시 보내지 않는다
  - **401이면 로그인 화면으로**: `client.ts`는 401을 받으면 등록된 처리(`setUnauthorizedHandler`)를 부르고 `ApiError(401)`로 끝난다. 처리는 라우터가 등록한다(client가 라우터를 몰라도 되게)
    - `ignoreUnauthorized`로 빼는 요청: 로그인(401 = 비밀번호 틀림), 로그인 확인 `me`(401 = 아직 로그인 안 함, 부르는 쪽이 판단)
  - 로그인 `POST /api/auth/login` `{username, password}` → `204`. `400`(빈 값, `errors`), `401`(틀림, 어느 쪽인지 알리지 않음), `429` + `Retry-After`(초, `ApiError.retryAfterSeconds`). 비밀번호 확인에 1초 남짓 걸린다(bcrypt)
  - 로그아웃 `POST /api/auth/logout` → `204`(로그인 안 했어도)
  - 세션은 7일 동안 안 쓰면 끝나고, 서버를 다시 시작해도 끝난다(서버 메모리). 쓰던 화면에서 401을 받으면 로그인 화면으로 가므로 **폼에 쓰던 내용은 사라진다** (드문 일이라 받아들임. 필요해지면 화면을 떠나지 않는 로그인 창을 검토)
- 소스 등록(`POST /api/sources`, 201)과 하나 조회(`GET /api/sources/{id}`, 없으면 404)
  - URL 중복은 **409**이고 `errors` 없이 `detail`("이미 등록된 URL: …")만 온다 → 화면은 URL 칸에 보여 준다
  - 이름·URL은 화면에서 앞뒤 공백을 지우고 보낸다. 서버의 URL 검증(`@HttpUrl`)은 공백을 지우기 전에 돌아서 `" https://..."`를 400으로 거절한다
  - HTML 소스는 `html`(선택자 설정, `itemSelector` 필수) 필수, 다른 유형은 보내면 400. API 유형은 수집기가 없어 400
  - 선택자 칸은 비우면 `null`(= 기본 동작)로 보낸다. 선택자 오류는 `errors`의 `html.itemSelector` 모양, 유형과 설정의 짝 오류는 `html`
  - 선택자 문법은 서버(jsoup)가 판단한다. jsoup 문법은 브라우저 CSS와 달라서(`:contains()` 등) 화면에서 `querySelector`로 미리 검사하지 않는다
  - 수집 전에 robots.txt를 확인한다(#21). 막히면 수집 실패로 `lastError`에 남는다 (API 변화 없음)
- HTML 선택자 미리보기 (`POST /api/sources/html-preview` `{url, html}` → 200, #26. 계약은 루트 `CLAUDE.md` "HTML 선택자 미리보기"): 실제 수집과 같은 단계를 거친 "저장될 모습"이고 저장하지 않는다
  - 요청은 등록과 같은 정리(주소 앞뒤 공백 제거, 빈 선택자 = null)를 한다(`toPreviewRequest`). 검증 오류(400)의 필드 이름도 등록과 같다(`url`, `html.itemSelector` 등)
  - 응답: `matchedCount`(맞은 요소), `maxItems`(200, 수집은 앞의 이만큼만), `articleCount`+`articles`, `skippedCount`+`skipped`. 목록은 각각 **앞 20개만** 오고 전체 수는 `…Count`. `position`은 맞은 요소 중 몇 번째(1부터). `finalUrl`은 리다이렉트됐을 때만 값이 있다(입력과 비교하지 않고 null인지만 본다 — 서버가 공백 제거·punycode로 바꾸므로 비교가 틀림)
  - 오류는 **상태 코드로만** 나눈다(`utils/htmlPreview.ts`의 `toPreviewFailure` → `utils/remoteFailure.ts`, 피드 찾기와 같이 씀): `422` = 입력(주소·선택자)을 고쳐야 함(맞는 요소 없음, robots.txt 금지, 내부 주소), **본문 있는** `502` = 상대 사이트에서 받지 못함(다시 시도). 서버 `detail`은 짧은 한국어 이유라 그대로 덧붙인다. 문구를 보고 분기하지 않는다(백엔드가 다듬을 수 있음)
    - 본문 없는 502는 앞단 프록시가 우리 서버에 닿지 못한 것이라 지금처럼 "서버에 연결할 수 없음". `ApiError.problem`이 있는지로 나눈다(`client.ts`는 그대로)
  - 서버가 요청 안에서 상대 사이트를 기다리므로 수 초 걸릴 수 있다(robots.txt + 페이지)
- 피드 찾기 (`POST /api/sources/feed-discovery` `{url}` → 200, #98. 계약은 루트 `CLAUDE.md` "피드 찾기"): 사이트 주소로 RSS·Atom 피드 후보를 찾는다. 저장하지 않는다
  - 응답 `{finalUrl, feeds: [{url, title, type, registeredSourceId}]}`. 후보가 없으면 `feeds: []`(오류가 아님. 사이트가 알려 주지 않은 것), 최대 20개
    - `url`은 **등록과 같은 모양**(공백 제거, 한글 도메인 punycode)이라 그대로 등록해도 된다. 넣은 주소가 피드 자체면 그 주소 하나가 후보
    - `title`은 소스 이름 최대 길이(100자)로 잘려 오거나 null. `type`은 `RSS`/`ATOM`. `registeredSourceId`는 같은 URL로 등록된 소스 id(없으면 null)
    - `finalUrl`은 미리보기와 같이 리다이렉트됐을 때만 값이 있다
  - 오류 나누기는 미리보기와 같다(`toDiscoveryFailure` → 공통 `utils/remoteFailure.ts`의 `toRemoteFailure`. 미리보기의 `toPreviewFailure`도 같은 함수에 문구만 다르게 넘긴다): `400`(`errors`에 `url`), `422`(피드도 HTML도 아님, robots.txt 금지, 내부 주소), 본문 있는 `502`(상대 사이트)
    - robots.txt가 막은 경로의 피드 주소를 넣으면 422지만 RSS 소스는 robots.txt를 보지 않아 **등록은 된다**. 그래서 422 안내에 "피드 주소를 알고 있으면 바로 등록할 수 있다"를 넣는다
  - 서버는 후보를 받아 피드인지 확인하지 않는다(틀린 후보는 등록 뒤 첫 수집의 `lastError`로)
- OPML 가져오기·내보내기 (#104, API는 루트 `CLAUDE.md` "OPML 가져오기·내보내기")
  - 가져오기 `POST /api/sources/opml-import`: 본문은 **파일 바이트 그대로**(인코딩은 서버가 XML 선언으로 판단하므로 화면에서 글자로 읽지 않는다). **저장하지 않고** 후보만 돌려준다 → `{feeds: [{url, name|null, labels, registeredSourceId|null}], skipped: [{title|null, xmlUrl, reason}]}`
    - 오류: `413`(1MB 넘음. 화면도 같은 한도로 보내기 전에 막는다), `422`(OPML이 아님·읽을 수 없음·500개 넘음, `detail`을 그대로 보여 줌). 문구를 보고 분기하지 않는다
  - 등록은 고른 후보마다 기존 등록 API(`POST /api/sources`, `{name, type: 'RSS', url, labels}`). 새 API를 두지 않아 검증·409·라벨 규칙이 등록 하나에만 있다. `409`는 "이미 등록된 주소"
    - 후보 `url`·`labels`는 서버가 등록과 같은 형태로 정리해 주므로 화면에서 다시 정리하지 않는다
  - 내보내기 `GET /api/sources/opml` → `text/x-opml`, `Content-Disposition: attachment; filename="news-aggregator-YYYYMMDD.opml"`. **RSS 소스만, 꺼진 소스 포함**, 라벨은 폴더로
- 소스 수정(`PATCH /api/sources/{id}`)은 **바꿀 필드만** 보낸다. 빠진 필드는 서버가 그대로 둔다 (`SourceUpdateRequest`의 필드는 모두 선택). **유형은 바꿀 수 없다**
  - URL이나 `html`을 바꾸면 수집 기록(조건부 요청 값, 실패 기록)이 초기화되고 바로 수집 대상이 된다
  - `html`은 보내면 설정 **전체**를 바꾼다 (일부 필드만 보내지 않음)
- 지금 수집(`POST /api/sources/{id}/fetch-now`, 202)은 다음 수집 시각을 당기기만 한다. 실제 수집은 백엔드 Dispatcher가 1분 안에 한다
  - 수집 결과가 기록됐는지는 `lastFetchedAt`이 바뀌었는지로 안다(실패해도 바뀐다. 성공 여부는 `consecutiveFailures`). `nextFetchAt`으로 판단하지 않는다: Dispatcher는 수집을 **시작할 때** 다음 수집 시각부터 미루고(`Source.claim`) 결과는 끝난 뒤 적는다(`recordSuccess`/`recordFailure`)
  - **꺼진 소스에 보내면 202를 받지만 수집되지 않는다** (Dispatcher는 켜진 소스만 고름). 그래서 화면에서 버튼을 막는다
- 소스 목록(`useSources`)은 화면마다 따로 불러온다 (기사 목록의 필터, 소스 관리). 함께 쓰는 상태 저장소(Pinia)는 아직 두지 않는다

## 주소(라우트) 규칙
- `/`: 기사 목록 (`ItemsView`), `/sources`: 소스 관리 (`SourcesView`), 그 밖의 주소: "페이지를 찾을 수 없습니다" (`NotFoundView`)
- `/sources/import`: OPML 가져오기 (`SourceImportView`, #104). 라우트 순서상 `:id/edit`보다 앞에 둔다
- `/sources/new`: 소스 추가, `/sources/:id/edit`: 소스 수정 (둘 다 `SourceFormView`). `/sources` 아래 자식 라우트로 묶어 상단 메뉴 "소스 관리"가 `router-link-active`로 활성 표시된다
  - id가 양의 정수가 아니면(`abc`, `0`) 요청 없이, 서버에 없으면(404) "소스를 찾을 수 없습니다"
  - 모달 대신 별도 화면: 뒤로 가기가 자연스럽고, 포커스 관리가 쉽고, 주소로 바로 들어갈 수 있다
- 기사 목록의 선택한 소스는 **주소의 `?sourceId=`가 기준**이다. 새로 고치거나 링크를 공유해도 같은 목록이 보인다
  - 필터를 고르면 `router.push`로 주소를 바꾼다. 브라우저 뒤로 가기로 이전 필터로 돌아갈 수 있다
  - 값은 `utils/query.ts`의 `parsePositiveInt`로 읽는다 (양의 정수만. `abc`, `0`, `-1`, `1.5`, 너무 큰 수는 무효)
  - 무효한 값은 "전체"로 보고 `router.replace`로 주소에서 지운다 (뒤로 가기 기록을 남기지 않음)
  - 다른 쿼리 값은 건드리지 않고 그대로 둔다 (나중에 검색어 등이 붙어도 함께 유지)
- 기사 목록의 검색어도 **주소의 `?q=`가 기준**이다. 소스 필터와 함께 쓰고(둘 다 맞는 기사), 바꾸면 `push`
  - 주소의 검색어는 정리한 모양(단어를 공백 하나로)으로 `replace`한다. 공백뿐이면 지운다
  - 한도를 넘은 검색어는 주소에 그대로 두고(사용자가 고칠 수 있게) 요청하지 않는다. 보내면 400이고 "다시 시도"해도 계속 실패하기 때문
  - 주소 정리(잘못된 `sourceId`, 검색어, 라벨)는 한 번의 `replace`로 한다. 따로 하면 둘 다 같은 옛 주소에서 시작해 한쪽 수정이 덮인다
- 기사 목록의 라벨도 **주소의 `?label=`이 기준**이다. 소스·검색어와 함께 쓰고(모두 맞는 기사), 바꾸면 `push`
  - 주소의 라벨은 서버와 같이 정리한 모양으로 `replace`한다. 공백뿐이면 지운다
  - 서버가 400을 줄 라벨(31자 이상, 제어 문자)은 검색어처럼 주소에 그대로 두고 요청하지 않는다. 이유와 "라벨 조건 지우기" 버튼을 보여 준다
- 기사 목록의 "즐겨찾기만"도 **주소의 `?bookmarked=true`가 기준**이다. 다른 조건과 함께 쓰고, 바꾸면 `push`(끄면 주소에서 뺌)
  - `true`만 켜짐(`utils/query.ts`의 `parseFlag`). 서버는 `yes`·`1` 등도 받지만 화면이 만드는 주소는 `true`뿐이라, 그 밖의 값(`false`, `abc`)은 다른 주소 정리와 한 번에 `replace`로 지운다
- 소스 관리의 라벨은 그 라벨의 기사 목록(`/?label=이름`)으로 가는 링크다
- 소스 관리의 소스 이름은 그 소스의 기사 목록(`/?sourceId=id`)으로 가는 링크다
- `/login`: 로그인 (`LoginView`, `meta.public` = 로그인 없이 여는 화면). 돌아갈 주소는 `?redirect=` (첫 화면 `/`이면 붙이지 않음)
  - 화면을 옮기기 전(`router.beforeEach`) 로그인을 확인한다. 로그인 안 했으면 `/login?redirect=가려던 주소`로, 로그인했는데 `/login`에 오면 돌아갈 곳으로
  - 쓰는 중에 API가 401을 주면(세션이 끝남) `replace`로 `/login?redirect=지금 주소`. 로그인하면 다시 `replace`로 돌아간다 → 뒤로 가기 기록에 로그인 화면이 남지 않는다
  - `redirect`는 앱 안의 주소만 받는다(`utils/redirect.ts`의 `safeRedirect`): `/`로 시작하고 `//`가 아니며 역슬래시·제어 문자가 없고 로그인 화면 자신이 아닌 것. 아니면 `/`. 주소창에서 누구나 바꿀 수 있는 값이라 그대로 쓰면 다른 사이트로 보내는 링크(열린 리다이렉트)가 된다

## 화면 규칙
- 보안
  - 서버에서 온 문자열(`title`, `summary`, `author`, 소스 이름 등)은 `{{ }}`로만 출력한다. **`v-html` 금지** (수집한 외부 글이므로 스크립트가 섞여 있을 수 있다)
  - 원문 링크는 `target="_blank" rel="noopener noreferrer"`. 열린 페이지가 `window.opener`로 이 화면을 조작하지 못하게 한다
  - 링크 주소는 `item.url`(원본)을 쓴다. `canonical_url`은 중복 판별용이라 응답에 없다
  - http/https가 아닌 주소(`javascript:` 등)는 링크로 만들지 않는다 (`utils/url.ts`의 `safeHttpUrl`). Vue는 `:href` 값을 걸러 주지 않는다
- 한글 도메인 표시 (#36, `utils/displayUrl.ts`의 `toDisplayUrl`, 디코딩은 `utils/punycode.ts`): 서버는 한글 도메인 소스 URL의 호스트를 punycode(`xn--…`)로 저장하고 응답한다. 사용자가 입력한 적 없는 값이라 **보이는 글자만** 한글로 바꾼다
  - 쓰는 곳: 소스 카드의 주소(링크 `href`는 저장된 값 그대로), 수정 폼 주소 칸의 처음 값, 미리보기의 이동한 주소(`finalUrl`, "이 주소로 바꾸기"도 한글로 넣어 주소 칸과 모양을 맞춤). 기사 주소(`item.url`, 미리보기의 기사 주소)는 수집한 원본 그대로라 바꾸지 않는다
  - **한글 라벨만 바꾼다**: 풀어서 한글 음절(가~힣)과 영문 소문자·숫자·하이픈뿐이고 한글이 하나 이상인 라벨만. 다른 문자 체계(키릴 `аррӏе` = `xn--80ak6aa92e` 같은 비슷한 글자 위장), 풀면 ASCII뿐인 라벨(`xn--abc-`는 `abc`와 다른 도메인), 깨진 punycode는 `xn--…` 그대로. 한글은 라틴 문자와 닮은 글자가 없어 이것만으로 위장에 쓰일 수 없으므로 원래 punycode를 함께 보여 주지 않는다
  - punycode → 유니코드 변환은 브라우저에 API가 없어(`new URL()`은 반대 방향만) RFC 3492 디코딩을 직접 구현했다. 필요한 것은 디코딩뿐이고 명세에 테스트 예시가 있어서. 32비트 넘침 검사 대신 `Number.isSafeInteger`와 U+10FFFF 검사(이유는 파일 주석)
  - URL을 `new URL()`로 나누지 않는다(호스트를 다시 punycode로 바꾸고 경로까지 정리함). 서버 `Source.toAsciiHost`처럼 `scheme://authority`를 정규식으로 떼어 호스트만 바꾸고, 사용자 정보·포트·경로·쿼리는 글자 그대로
  - 수정 폼: 바뀐 필드만 보낼 때 원래 주소도 `toDisplayUrl`로 바꿔 비교한다(`buildSourcePatch`). 아니면 손대지 않은 주소가 바뀐 것으로 잡힌다. 한글로 고쳐 보내도 서버가 같은 punycode로 바꾼다. 사용자가 일부러 punycode로 바꿔 넣으면 "바뀜"으로 보내지만 서버는 같은 URL이라 아무것도 바꾸지 않으므로 막지 않는다
- 기사 검색 (`SearchBox`, `ItemsView`)
  - 입력할 때마다가 아니라 Enter·"검색" 버튼으로 보낸다: 글자마다 요청이 나가지 않고, 뒤로 가기 기록이 검색 단위로 남는다
  - `<form role="search">` + `<input type="search">`(브라우저 지우기 버튼). 비우고 보내면 검색을 지운다
  - 한도를 넘으면 칠 때 칸 아래에 "지금 몇 단어·몇 자"를 알리고(`aria-live`, `aria-invalid`), `setCustomValidity`로 보내기를 막는다
  - 목록 위에 "'경제' 검색 결과"와 "검색 지우기" 버튼. 안내 영역은 늘 두고 내용만 바꾼다(화면 낭독기가 바뀐 검색어를 읽음)
  - 맞는 기사가 없으면 "'경제'에 맞는 기사가 없습니다." (`ItemList`의 `emptyMessage`. 검색이 아닐 때는 "아직 수집한 기사가 없습니다.")
  - 검색 단어 강조: 제목·요약에서 맞은 부분을 `<mark>`로 (`HighlightedText`, `utils/highlight.ts`)
    - **HTML 문자열을 만들지 않는다**: 글을 조각으로 나눠 조각마다 `{{ }}`로 출력하고 맞은 조각만 `<mark>`로 감싼다. `v-html` 금지 규칙을 그대로 지킨다
    - 대소문자 무시(서버 `ilike`와 같게), 정규식 특수 문자는 이스케이프, 겹치면 긴 단어 먼저
    - 한계: 요약은 3줄 제한이라 3줄 밖에서 맞은 단어는 보이지 않는다. PostgreSQL과 JS의 대소문자 규칙이 드물게 달라 강조가 빠질 수 있다 (검색 결과에는 영향 없음)
- 시각 표시: `displayAt`을 보여 준다. `publishedAt`이 null이면(수집 시각으로 대체된 경우) "수집" 표시를 붙여 구분한다
- 요약(`summary`)은 길이 제한 없이 오므로 화면에서 3줄로 제한한다 (CSS `line-clamp`)
- 제목은 `word-break: keep-all`: 한국어 단어 중간에서 줄이 바뀌지 않게 한다
- 색은 `assets/main.css`의 CSS 변수로만 쓴다. 다크 모드(`prefers-color-scheme`)는 변수 값만 바꾼다
- 로딩 중, 빈 목록, 오류 상태를 각각 보여 준다. 오류가 나면 다시 시도할 수 있게 한다
- 상단 메뉴(`App.vue`)는 `RouterLink`. 지금 화면은 vue-router가 붙이는 `aria-current="page"`로 표시한다 (스크린 리더도 같은 정보를 읽음)
  - 로그인하면 메뉴 옆에 아이디와 "로그아웃" 버튼. 로그인 화면에서는 메뉴를 숨긴다(눌러 봐야 로그인 화면으로 온다)
  - 로그아웃은 서버가 `204`를 준 뒤에만 로그인 화면으로 간다. 실패하면 세션이 그대로이므로 화면을 두고 메뉴 아래 `role="alert"`로 알린다
- 로그인 화면 (`LoginView`)
  - 아이디·비밀번호 `required`, `maxlength=200`(서버와 같음), `autocomplete="username"`/`"current-password"`(비밀번호 관리자가 채우게). 들어오면 아이디 칸에 포커스. 비밀번호는 앞뒤 공백을 지우지 않는다(비밀번호의 일부일 수 있다)
  - 보내는 동안 버튼을 막고 "로그인 중…" (비밀번호 확인이 1초 남짓)
  - 오류: `400`은 칸 아래(첫 칸으로 포커스), `401`은 폼 위 `role="alert"` + 비밀번호 칸을 비우고 그리로 포커스, `429`는 `Retry-After`로 "약 n분 뒤에 다시 시도하세요"(`utils/formatWait.ts`, 분은 올림), 그 밖은 `describeError`
- 소스 상태 (`utils/sourceStatus.ts`, 위에서부터 먼저 맞는 것): 꺼짐(`enabled=false`) → 실패 중 n회 연속(`consecutiveFailures>0`) → 수집 대기(`lastFetchedAt=null`) → 정상
  - 마지막 오류(`lastError`)는 값이 있을 때만 보여 준다 (수집에 성공하면 서버가 지운다). 수집 주기는 "1시간 30분"처럼 (`utils/formatInterval.ts`)
- 다음 수집: 꺼져 있으면 "꺼져 있음", 켜져 있고 시각이 이미 지났으면 "곧 수집 (1분 안)"(`isFetchDue`), 아니면 시각
  - 지금 수집 직후나 오래 꺼 두었다 다시 켠 소스는 지난 시각이 되는데, 그대로 보여 주면 헷갈린다
- 소스 행의 버튼(켜기/끄기, 지금 수집, `useSourceActions`):
  - 화면은 **서버 응답으로만** 바꾼다(`useSources.replace`). 낙관적 갱신(먼저 바꾸고 실패하면 되돌리기)은 하지 않는다. 버튼 하나 누르고 기다리는 화면이라 단순한 쪽이 낫다 (기사 즐겨찾기는 낙관적 갱신, 아래 "기사 즐겨찾기")
  - 상태(진행 중, 오류, 안내)는 행마다 따로. 처리 중인 행은 두 버튼을 모두 막고(두 번 누르기·요청 엇갈림 방지), 다른 행은 계속 쓸 수 있다
  - 버튼이 처리 중이면 "새로 고침"을, 목록을 받는 중이면 버튼을 막는다. 늦게 도착한 목록이 방금 바꾼 행을 옛 값으로 덮지 않게
  - 새로 고침하면 이전 안내·오류는 지운다. 화면을 떠나면 기다리던 응답은 버린다(abort)
  - 꺼진 소스의 "지금 수집"은 막고 "꺼진 소스는 수집하지 않습니다"를 `aria-describedby`로 연결한다
  - 끄기 확인창은 두지 않는다 (다시 켜면 되는 동작)
- 수집 결과 자동 확인 (#89, `useCollectionWatch`, 주기 실행은 `usePolling`): 결과를 기다리는 소스가 있는 동안 소스 목록을 15초마다 조용히 다시 받는다
  - 기다리기 시작: 받은 목록에 켜져 있고 다음 수집 시각이 지난 소스("곧 수집")가 있으면. 지금 수집, 새 소스, 주소·선택자 변경, 다시 켬이 모두 이 상태라 누른 버튼을 따로 기억하지 않는다
  - 결과가 기록되면(`lastFetchedAt`이 바뀜, 위 "지금 수집") 그 행 안내를 "수집했습니다." / "수집하지 못했습니다."로 바꾼다(`useSourceActions.notify`, 처리 중인 행은 건드리지 않음). "지금 수집" 직후 안내는 "1분 안에 수집됩니다. 결과를 자동으로 확인합니다."
  - 끄면 기다리지 않는다. 5분이 지나도 결과가 없으면 그 소스는 그만 확인한다(수집기가 멈췄거나 밀린 경우 끝없이 요청하지 않게). 그 소스에 행 버튼을 누르거나 "새로 고침"을 누르면 다시 센다
  - **행 버튼을 막지 않는다**: 자동 확인은 "불러오는 중"(`loading`)을 쓰지 않고 받은 목록으로 통째로 바꾼다(`useSources.replaceAll`). 15초마다 버튼이 잠깐씩 막히면 누르기 불편하다
    - 대신 자동 확인이 비켜선다: 행 버튼이 처리 중이거나 직접 새로 고치는 중이면 멈추고 진행 중인 요청을 취소한다(늦게 온 목록이 방금 바꾼 행을 덮지 않게, "새로 고침"과 행 버튼이 서로를 막는 것과 같은 이유). 끝나면 한 주기 뒤 다시. 그 뒤에 받은 목록은 버튼 응답보다 새 것이다
  - 탭이 보일 때만, 실패는 알리지 않고 다음 주기에. 새 기사 수는 응답에 없어 알리지 않는다
- 라벨 (#54). 칩 모양은 전역 `.label-chip`(`assets/main.css`)으로 맞춘다. 라벨 이름도 서버에서 온 문자열이라 `{{ }}`로만
  - 소스 카드: 이름 아래 라벨 칩, 누르면 그 라벨의 기사 목록. `aria-label`은 "AI 라벨의 기사 보기"
  - 기사 카드: 소스 이름 옆에 작게(링크 아님, 필터는 위 칩 줄로). 화면 낭독기에는 "라벨:"을 먼저 읽힌다(`.visually-hidden`)
  - 기사 목록 필터 (`LabelFilter`): 소스 필터 아래 "라벨: 전체 · AI · 경제" 칩 줄. 칩은 토글 버튼(`aria-pressed`, `role="group"`), 하나만 고르고, 고른 칩을 다시 누르면 해제
    - 라디오 묶음으로 만들지 않은 이유: 다시 눌러 해제하는 동작이 라디오와 맞지 않고, Tab으로 칩마다 옮겨 가는 편이 칩 줄의 생김새와 맞다
    - 고른 칩은 색과 함께 굵기도 바꾼다(색만으로 구분하지 않음)
    - 라벨이 하나도 없고 고른 것도 없으면 줄을 그리지 않는다. 주소로 고른 라벨이 목록에 없으면(지운 라벨) 따로 칩으로 보여 준다(소스 필터의 "소스 #id"와 같은 이유). 쓸 수 없는 라벨이면 어느 칩도 눌린 상태가 아니다
    - 빈 목록 문구에 조건을 넣는다(`emptyItemsMessage`): "'AI' 라벨이 붙은 소스의 기사가 없습니다."
  - 폼의 라벨 칸 (`LabelInput`, `v-model`은 라벨 배열): 붙인 라벨은 칩(× = "AI 라벨 빼기"), 그 아래 입력 칸 + "추가"
    - Enter·"추가"로 붙인다. Enter가 폼을 보내지 않게 막고, **한글 조합 중 Enter**(`isComposing`/`keyCode 229`)는 건너뛴다(조합을 끝내는 키라 반쯤 된 글자가 붙음)
    - 기존 라벨 이름을 `datalist`로 제안한다. 대소문자만 다른 기존 라벨이 있으면 알리고 "'AI' 붙이기" 버튼(서버는 다른 라벨로 보므로 같은 뜻이 둘로 갈리지 않게)
    - 정리 결과가 규칙에 맞지 않으면 칸 아래에 이유. 이미 붙은 이름은 "이미 붙어 있습니다"로 알리고 칸을 비운다. 10개가 차면 칸을 막는다
    - 입력 칸에 붙이지 않은 글자가 남았으면 `setCustomValidity`로 저장을 막는다("추가"를 잊고 저장하면 말없이 빠지므로)
    - 붙이고 뺀 결과는 `.visually-hidden` 안내 영역(`aria-live`)으로 읽힌다. 빼면 입력 칸으로 포커스(누른 버튼이 사라지므로)
    - 서버 오류(`labels`)는 다른 칸처럼 칸 아래 + 포커스(`defineExpose({ focus })`로 입력 칸에)
- HTML 소스 카드에는 접힌 "선택자 설정"(`<details>`)으로 설정된 선택자만 `<code>`로 보여 준다 (비운 칸 = 기본 동작이라 생략)
- 소스 등록/수정 폼 (`SourceForm` = 입력·표시, `SourceFormView` = 불러오기·저장·이동, 값 계산은 `utils/sourceForm.ts`)
  - 검증은 두 겹: 브라우저 기본 검증(`required`, `maxlength=100`, `type=url`, `min=5`/`max=1440`)으로 보내기 전에 알리고, 최종 판단은 서버
    - 브라우저가 못 잡는 규칙은 `setCustomValidity`로 더한다: 공백만 있는 이름, http/https가 아닌 주소(`type=url`은 `ftp://`도 통과)
  - 서버 오류: `errors`는 칸 아래(`aria-invalid` + `aria-describedby`), 409는 URL 칸, 폼에 없는 필드(`html` 등)와 그 밖의 오류는 폼 위쪽 `role="alert"`. **첫 번째 틀린 칸으로 포커스를 옮긴다**. 그 칸을 고치면 그 칸의 오류만 지운다
  - 수정은 바뀐 필드만 PATCH (`buildSourcePatch`, 공백만 다르면 안 바뀐 것). 바뀐 것이 없으면 저장 버튼을 막는다. URL을 바꾸면 "수집 기록이 초기화된다"고 칸 아래에 알린다
  - 유형: 등록할 때 RSS·HTML을 고를 수 있다 (API는 준비 중). 수정할 때는 글자로만 보여 준다
  - HTML 선택자 (`utils/htmlSelectors.ts`): 유형이 HTML일 때만 `fieldset`("HTML 선택자")을 보여 주고 보낸다
    - 기사 요소(`itemSelector`)만 필수(`required`, 공백만 있으면 `setCustomValidity`), 모든 칸 `maxlength=500`. 칸 아래에 "비우면 무엇을 쓰는지"를 적는다
    - 시간대는 `datalist` 추천(Asia/Seoul, UTC, `Intl.supportedValuesOf`)을 붙인 글자 칸. 목록 밖 값도 넣을 수 있고 판단은 서버(Java `ZoneId`)
    - 다른 유형으로 바꿔도 입력한 선택자는 지우지 않는다(다시 HTML로 오면 그대로). 보내지만 않는다
    - 수정할 때 하나라도 바뀌면 설정 **전체**를 보낸다. 서버와 같은 정리(공백 제거, 빈 칸 = null) 뒤 비교해서, 공백만 다르면 안 바뀐 것. 바뀌면 "수집 기록이 초기화된다"고 알린다
    - JavaScript로 그리는 페이지는 수집할 수 없고, 맞는 기사가 없으면 수집 실패가 된다는 것을 폼 위쪽에 안내한다. 저장 전에 미리보기로 확인하게 한다
  - 선택자 미리보기 (#26, `useHtmlPreview` = 요청·상태, `HtmlPreviewResult` = 결과 표시): 선택자 칸 묶음 맨 아래의 "미리보기" 버튼, 결과는 그 아래
    - 별도 화면·모달로 빼지 않는다: 선택자를 고치고 다시 눌러 보는 일을 되풀이하므로 입력과 결과가 한 화면에 있어야 한다. 등록·수정 모두
    - 버튼은 `type="button"`(폼을 보내지 않음). 미리보기에 쓰는 칸(주소, 기사 요소)만 `reportValidity`로 검사한다 → 이름·주기를 채우기 전에도 미리볼 수 있다
    - 보내는 동안 버튼을 막고 "미리보는 중…". 다시 미리보면 이전 결과를 지운다(어느 입력의 결과인지 헷갈리지 않게). 이전 요청은 취소하고 늦게 온 응답은 버린다. 폼을 떠나면 취소
    - 안내 영역(`aria-live`)은 늘 두고 "미리보는 중…" / "미리보기 결과: 맞은 요소 4개, 저장될 기사 3개, 건너뛸 기사 1개"로 바꾼다. 결과로 포커스를 옮기지 않는다(선택자를 고치던 칸에 머물게)
    - 결과: 저장될 기사(몇 번째, 제목 링크, 주소 전체, 요약 3줄, 발행 시각 또는 "발행 시각 없음 (수집 시각으로 표시됩니다)"), 건너뛸 기사(몇 번째, 이유, 꺼낸 주소는 글자로). 잘려 왔으면 "앞의 n개만", 맞은 요소가 `maxItems`를 넘으면 "실제 수집은 앞의 200개만"
      - 주소를 다 보여 주는 이유: 링크 선택자가 맞는지(목록 페이지 자신이나 엉뚱한 곳을 가리키지 않는지) 보려면 링크 글자만으로는 모자란다
      - 외부 글이라 모두 `{{ }}`, 링크는 `safeHttpUrl` + `rel="noopener noreferrer"` (위 "보안")
    - 오류: 400은 등록과 같이 칸 아래 + 첫 칸으로 포커스(다른 칸의 저장 오류는 그대로), 422·502·그 밖은 버튼 아래 `role="alert"`에 안내 + 서버 `detail`
    - **미리본 뒤 주소나 선택자를 고치면** 결과는 두고 "바뀌었으니 다시 미리보라"고 알린다(고치기 전과 비교할 수 있게). 정리한 값으로 비교해서 공백만 다르거나 이름·주기를 고친 것은 바뀐 것이 아니다
    - `finalUrl`이 있으면 "입력한 주소는 …(으)로 이동합니다"와 **"이 주소로 바꾸기"** 버튼(주소 칸만 바꾸고 저장은 사용자가). 등록한 주소는 이동해도 서버가 바꾸지 않아 수집마다 한 번 더 요청하기 때문. 누르면 결과를 "그 주소로 미리본 것"으로 바꾸고(같은 페이지라 다시 요청하지 않음) 버튼이 사라지므로 주소 칸으로 포커스
  - 피드 찾기 (#98, `useFeedDiscovery` = 요청·상태, `FeedDiscoveryResult` = 후보 표시, 칸 채우기는 `utils/feedDiscovery.ts`의 `pickFeed`): 주소 칸 바로 아래의 "피드 찾기" 버튼, 결과는 그 아래
    - **등록할 때, 유형이 RSS일 때만** 보인다. 수정 폼에서는 주소를 바꾸면 수집 기록이 초기화되므로 고르기 쉽게 만들지 않는다. 다른 유형으로 바꾸면 결과·안내를 치운다(입력한 주소는 그대로)
    - 주소 칸을 따로 두지 않고 **같은 주소 칸**을 쓴다: 사이트 주소를 넣고 찾고, 고르면 그 칸이 피드 주소로 바뀐다. 칸에 연결한 안내(`aria-describedby`)로 알린다
    - 버튼은 `type="button"`, 주소 칸만 `reportValidity` → 이름을 채우기 전에도 찾는다. 보내는 동안 막고 "찾는 중…". 다시 찾으면 이전 결과를 지우고 이전 요청은 취소, 늦게 온 응답은 버린다. 폼을 떠나면 취소
    - 결과: 제목 "'찾은 주소'에서 찾은 피드"(이동했으면 "(… (으)로 이동한 페이지)"). 고르면 주소 칸이 바뀌므로 **찾은 주소를 따로 기억**해 제목에 쓴다(`searchedUrl`). 후보마다 이름(없으면 주소), RSS/Atom 표시, 주소(한글 도메인은 한글)
    - 후보 고르기는 **후보마다 버튼**("이 피드 쓰기", `aria-label`에 이름). 라디오 묶음은 화살표 키로 옮기기만 해도 골라져 칸이 계속 바뀐다. 이미 등록된 후보는 등록하면 409라 버튼 대신 "이미 등록됨" + 그 소스 수정 화면 링크
    - 고르면: 주소 칸 = 후보 주소(한글 도메인은 한글로, 다른 주소 칸과 같은 모양). 이름 칸은 **비었거나 앞서 자동으로 채운 그대로일 때만** 후보 제목으로(제목이 없으면 비움). 사용자가 쓴 이름은 두고, 마음을 바꿔 다른 후보를 고르면 자동 이름도 따라간다. 주소 칸에 든 후보에 "✓ 주소 칸에 넣음". 저장은 사용자가
    - 고른 뒤 포커스는 누른 버튼에 둔다(버튼이 그대로 있음). 무엇을 바꿨는지는 안내 영역(`aria-live`)으로: "'이름' 피드 주소를 주소 칸에 넣었습니다. 이름도 채웠습니다." 안내 영역은 진행 중 → 고른 안내 → 결과 요약("피드 n개를 찾았습니다." / 없으면 "사이트에서 RSS 링크를 찾아 직접 넣어 주세요") 순으로 하나만
    - 오류는 미리보기와 같다: 400은 주소 칸 아래 + 포커스, 422·502·그 밖은 버튼 아래 `role="alert"` + 서버 `detail`
    - 외부 글(피드 제목)이라 `{{ }}`로만
  - 저장 중에는 버튼을 막는다(두 번 보내기 방지). 저장 중에 화면을 떠났으면 응답이 와도 목록으로 끌고 가지 않는다
  - 저장하면 목록으로 돌아가 결과 안내("'경향' 소스를 등록했습니다.")를 **한 번만** 보여 준다 (`composables/flash.ts`)
    - 주소(`?saved=`)나 `history.state`에 넣지 않는다: 새로 고침·뒤로 가기 때 다시 뜬다. 모듈 변수는 페이지를 새로 읽으면 사라진다
    - 안내로 포커스를 옮긴다 (SPA는 화면이 바뀌어도 포커스가 그대로라 화면 낭독기가 결과를 놓친다)
  - 넣지 않은 것: 삭제 버튼(API 없음, 끄기로 대신), 저장하지 않고 떠날 때 확인창(칸이 적은 폼. 필요하면 `onBeforeRouteLeave`)
- OPML 가져오기 (#104, `SourceImportView`, 읽기 `useOpmlImport`, 등록 `useBulkRegister`, 후보 목록 `OpmlCandidateList`, 규칙·문구 `utils/opml.ts`)
  - **별도 화면**(`/sources/import`, 소스 관리 위 "OPML 가져오기" 링크): 후보가 수백 개일 수 있어 폼 안에 넣으면 길어지고, 뒤로 가기·포커스가 화면 단위로 자연스럽다
  - 파일을 고르면 바로 읽어 후보를 보여 준다. 고르기만 해서는 등록되지 않는다고 칸 아래에 적는다. 다른 파일을 고르면 이전 요청은 취소하고 등록 결과도 치운다
    - 안내 영역(`aria-live`)에 "피드 N개를 찾았습니다. 그중 n개는 이미 등록돼 있습니다. 등록할 수 없는 항목 n개는 건너뜁니다." 오류는 `role="alert"`
  - 후보: 체크박스 + 이름 + 주소(`toDisplayUrl`) + 라벨 칩. 처음에는 등록할 수 있는 것을 **모두 고른 상태**(가져오는 목적이 대부분 전부 옮기기). "모두 고르기"/"모두 해제"
    - 이미 등록된 후보(`registeredSourceId`)와 이번에 등록한 후보는 막고 "이미 등록됨 · 보기"/"✓ 등록함 · 보기"(수정 화면 링크)
    - **이름은 이 화면에서 고치지 않는다**: 칸이 수백 개가 되고, 등록 뒤 수정 화면에서 고칠 수 있다. 이름이 없으면 주소의 호스트(한글 표시, 100자까지)로 등록한다
  - 등록: "N개 등록"을 누르면 **하나씩 차례로** 보낸다(DB 저장뿐이라 수백 개도 몇 초). 진행 표시(`<progress>`, "등록 중 d / t")와 "중지"
    - "중지"는 보낸 요청을 취소하지 않고 그 응답을 기다린 뒤 멈춘다: 취소하면 서버가 저장했는지 알 수 없다
    - 한 후보가 실패해도 계속하고 그 행에 "등록하지 못함: 이유"(실패한 후보는 고른 채로 남아 다시 누르면 다시 보냄). 401(로그인 화면으로 감)과 서버에 닿지 못함은 남은 것도 실패하므로 멈춘다
    - 화면을 떠나면 기다리던 요청을 취소한다(이미 등록한 것은 소스 목록에 있다)
    - 누른 버튼이 진행 표시로 바뀌므로 포커스를 진행 표시로, 끝나면 사라지므로 요약("N개 등록했습니다. n개는 등록하지 못했습니다. n개는 보내지 않고 멈췄습니다.", `role="status"`)으로 옮긴다
    - 등록 중에는 파일 선택·고르기를 막는다(목록이 바뀌면 진행 중인 묶음과 엇갈림)
  - 건너뛴 항목(주소가 없거나 http/https가 아님)은 접힌 `<details>`에 이름·주소(글자, 링크 아님)·이유
- OPML 내보내기 (#104, `useOpmlExport`, 저장은 `utils/download.ts`): 소스 관리 위 "OPML 내보내기" 버튼
  - `<a href download>` 대신 **fetch + Blob**: 링크는 오류(401, 서버 꺼짐)를 화면이 알 수 없어 JSON 오류 본문이 파일로 저장되거나 아무 일도 안 일어난다. 받은 Blob을 `URL.createObjectURL` + 숨긴 `<a download>`로 저장하고 주소는 곧 풀어 준다
  - 파일 이름은 `Content-Disposition`에서 읽는다(`filename*` 우선, 경로 문자가 있으면 버림). 없으면 `news-aggregator.opml`
  - 끝나면 툴바 아래 안내(`aria-live`): "'파일' 파일을 내려받았습니다. RSS 소스만 들어 있습니다(꺼진 소스 포함)." HTML 소스가 있으면 "HTML 소스 n개는 OPML로 나타낼 수 없어 빠졌습니다."(받아 둔 소스 목록으로 셈). 실패는 `role="alert"`
- 화면 이동 (#31, `App.vue`, 라우트 `meta.title`, `utils/pageTitle.ts`). SPA는 화면이 바뀌어도 페이지를 새로 읽지 않으므로 탭 제목과 포커스를 직접 바꾼다
  - 탭 제목: "화면 · News Aggregator". 라우트마다 `meta.title`(글자, 또는 라우트를 받는 함수)을 두고 `App.vue` 한 곳(`watchEffect`)에서 바꾼다. 화면이 따로 바꾸지 않는다(라우터와 화면이 번갈아 덮으면, 예를 들어 소스만 바꿨는데 검색어 제목이 지워진다)
    - 기사 목록은 주소의 검색어·라벨·즐겨찾기를 넣는다: "'경제' 검색 · 'AI' 라벨 · 즐겨찾기 · 기사". 서버와 같이 정리하고, 제어 문자는 빼고, 30자(코드 포인트)를 넘으면 자른다. `document.title`은 HTML로 해석되지 않는다
    - API로 받아야 아는 값(소스 이름)은 넣지 않는다. 받기 전과 후에 제목이 바뀌지 않게
  - 포커스: 다른 화면(경로)으로 옮기면 새 화면의 제목(`h2`, `tabindex="-1"`)으로. 화면 낭독기가 화면 이름을 읽는다. `main` 전체로 옮기면 본문을 통째로 읽을 수 있어 제목으로
    - 판단은 `router.afterEach`에서: 실패한 이동, 첫 이동(`from === START_LOCATION`), 경로가 같은 이동(쿼리만 바뀜: 검색, 필터, 메뉴 "기사"로 조건 풀기)은 옮기지 않는다
    - 앱은 그린 뒤에 첫 이동이 끝나므로(`main.ts`) "경로가 바뀌었는지"만 보면 첫 진입에도 옮긴다. `START_LOCATION`으로 따로 거른다
    - 새 화면이 그려질 때 스스로 포커스를 옮겼으면(로그인 아이디 칸, 저장 안내) 그대로 둔다: `nextTick` 뒤에 포커스가 이미 `main` 안에 있으면 건드리지 않는다. 화면마다 규칙을 따로 두지 않아도 된다
    - 화면마다 `h2` 제목이 하나 있어야 한다. 보이는 제목이 없는 기사 목록은 `.visually-hidden` 제목("기사 목록"). 없으면 `main`으로
  - 제목 단계: `h1` 앱 이름(헤더), `h2` 화면, `h3` 카드(기사, 소스)
  - "본문으로 건너뛰기": 헤더 맨 앞의 링크. 평소에는 화면 밖에 두고 포커스를 받으면 보인다. 누르면 `main`(`tabindex="-1"`)으로 포커스만 옮기고 기본 동작은 막는다(`#main`이 주소에 붙으면 공유하는 주소에 남고 라우터가 이동으로 볼 수 있다). 로그인 화면은 메뉴가 없어 두지 않는다
  - 스크립트로만 포커스를 받는 요소(`tabindex="-1"`: 화면 제목, 본문, 저장 안내)는 포커스 테두리를 그리지 않는다(`assets/main.css`). 누를 수 있는 것이 아니라 읽기 시작할 위치라서
- 새 기사 알림 (#32, `useNewItemsCheck`, 주기 실행은 `usePolling`): 기사 목록을 열어 둔 동안 1분마다(서버 수집 주기) 새 기사가 들어왔는지 확인한다
  - **목록은 저절로 바꾸지 않는다**: 읽던 위치가 밀리거나 "더 보기"로 받은 기사가 사라지지 않게. 목록 위에 "새 기사가 있습니다 · 보기" 버튼만 띄운다
    - 버튼은 높이 0인 줄에 `position: sticky`로 붙여, 아래로 읽는 중에도 화면 위에 보이고 생기고 사라질 때 목록이 밀리지 않는다. 그 줄은 `align-items: flex-start`여야 버튼이 줄 높이(0)로 찌그러지지 않는다
    - 누르면 첫 페이지부터 다시 불러오고(`useItems.reload`) 맨 위로 스크롤하고 목록 제목(`h2` "기사 목록")으로 포커스(누른 버튼이 사라지므로, 화면 낭독기가 처음부터 읽게)
    - 화면 낭독기에는 늘 있는 `.visually-hidden` 안내 영역(`aria-live`)으로 "새 기사가 있습니다."
  - 판단: 받은 맨 위 기사가 지금 맨 위 기사보다 앞이면 새 기사. 목록이 비어 있었으면 한 건이라도 오면. 개수는 알 수 없어("있음"만) 찾으면 누를 때까지 더 확인하지 않는다
  - 확인하는 때: 첫 페이지를 받은 뒤부터(`loaded`), 조건이 있을 때(검색어·라벨이 잘못돼 목록을 요청하지 않으면 확인도 안 함), **탭이 보일 때만**. 조건이 바뀌거나 다시 불러오면 알림을 내리고 한 주기부터 다시 센다
  - 주기 실행 (`usePolling`, 다른 화면의 자동 갱신에도 쓸 수 있게 따로 둠): 다음 실행은 앞 실행이 **끝난 뒤** 예약(`setTimeout`을 이어 걸기, 응답이 늦어도 겹치지 않음). 탭이 가려지면(`visibilitychange`) 예약을 지우고 진행 중인 요청을 취소한다. 다시 보이면 마지막 확인에서 한 주기가 지났으면 바로, 아니면 남은 시간만 기다린다(탭을 자주 오가도 요청이 몰리지 않게)
  - 실패는 알리지 않고 다음 주기에 다시. 401이면 다른 요청처럼 로그인 화면으로 간다(서버를 다시 시작하면 세션이 끝나므로, 돌아왔을 때 바로 로그인하는 편이 낫다)
  - 받아들인 한계: 발행 시각이 오래된 기사가 늦게 수집되면 목록 중간에 들어가 알리지 못한다(맨 위만 비교). 탭을 보이게 열어 두면 확인 요청이 세션을 계속 살려 7일 만료가 오지 않는다(혼자 쓰는 앱)
- 기사 즐겨찾기 (#94, `useBookmarks` = 요청·상태, 별 버튼은 `ItemCard`, 필터는 `BookmarkFilter`)
  - 별 버튼: 제목 줄 오른쪽의 토글 버튼(`aria-pressed`). 이름은 "○○ 즐겨찾기"(기사마다 같은 버튼이라 제목을 넣음), 눌린 상태는 색과 모양(☆ → ★)으로, 별 글자는 `aria-hidden`. 누를 곳은 1.75rem 이상
  - **낙관적 갱신** (소스 행 버튼의 "서버 응답으로만"과 다르게 정함): 누르면 바로 바뀌고 요청은 뒤에서. 목록을 훑으며 여러 기사를 빠르게 누르는 동작이라 응답마다 기다리게 하지 않는다. 요청이 멱등(PUT/DELETE)이고 실패가 드물어 되돌릴 일이 적다
    - **기사마다 요청은 하나씩**: 요청 중에 다시 누르면 원하는 값만 바꾸고, 앞 요청이 끝나면 서버가 확인한 값과 다를 때만 이어서 보낸다. 동시에 보내면 PUT과 DELETE가 엇갈려 도착해 화면과 서버가 달라질 수 있다. 여러 번 눌러 원래 값으로 돌아오면 더 보내지 않는다
    - 실패하면 **서버가 마지막으로 확인한 값**으로 되돌리고 그 기사 아래 `role="alert"`("즐겨찾기를 바꾸지 못했습니다. 이유"). 다시 누르면 지운다. 다른 기사는 그대로 쓸 수 있다
    - 확인된 값은 목록의 기사(`useItems.setBookmarked`)에 적는다. 화면을 떠나면 진행 중인 요청은 취소(abort)하고 알리지 않는다
  - "즐겨찾기만" 필터: 라벨 칩 줄 아래의 토글 버튼(`.label-chip` 모양, `aria-pressed`, ☆/★)
    - 그 목록에서 별을 빼도 **다시 불러올 때까지 남긴다**: 잘못 눌렀을 때 그 자리에서 되돌릴 수 있고, 누른 곳이 사라져 포커스를 잃지 않는다
    - **새 기사 확인을 하지 않는다**: 새로 수집한 기사는 즐겨찾기가 아니므로 확인할 것이 없다(`useNewItemsCheck`에 조건 `null`)
    - 빈 목록 문구·탭 제목에 넣는다: "즐겨찾기한 기사가 없습니다.", "'AI' 라벨·선택한 소스에 즐겨찾기한 기사가 없습니다.", "즐겨찾기 · 기사"
- 같은 글자의 버튼이 여러 행에 있으면 `aria-label`에 대상 이름을 넣는다 ("경향 끄기"). 스크린 리더로 버튼만 훑어도 구분된다
- 결과 안내 영역(`aria-live="polite"`)은 늘 두고 내용만 바꾼다. 영역이 내용과 함께 생기면 스크린 리더가 읽지 않을 수 있다. 오류는 `role="alert"`

## 코드 작성 규칙
- 컴포넌트는 `<script setup lang="ts">`. 컴포넌트 파일 이름은 PascalCase (`ItemList.vue`)
- 데이터 가져오기와 상태(로딩, 오류, 다음 커서)는 컴포저블(`src/composables/useXxx.ts`)에 두고, 컴포넌트는 표시에 집중한다
- 표시용 변환(시각 포맷 등)은 `src/utils/`의 순수 함수로 두고 단위 테스트한다
- npm 스크립트는 Windows에서도 돌아가게 쓴다 (`rm -rf`, `&&` 연결 셸 문법 등 bash 전용 명령 금지)

## 구조
```
frontend/
├── CLAUDE.md
├── package.json, package-lock.json, vite.config.ts, vitest.config.ts, playwright.config.ts, tsconfig*.json(e2e는 tsconfig.e2e.json)
├── eslint.config.ts, .oxlintrc.json, .prettierrc.json, .gitignore
├── index.html
├── e2e/                          # 실제 브라우저 테스트 (화면·흐름별 *.spec.ts: login, items, newItems, bookmarks, sourceForm, labels, htmlPreview, feedDiscovery, opml, navigation). support/: fakeApi.ts(가짜 백엔드), fixtures.ts(테스트마다 api), data.ts(예시 데이터)
└── src/
    ├── main.ts, App.vue          # App: 상단 메뉴 + RouterView
    ├── router/index.ts           # routes, createAppRouter(history) (테스트는 메모리 history로 만든다)
    ├── views/                    # 주소 하나 = 화면 하나: ItemsView, SourcesView, SourceFormView(등록/수정), SourceImportView(OPML 가져오기), LoginView, NotFoundView
    ├── assets/main.css           # 색 변수, 기본 글꼴, 전역 클래스(.visually-hidden, .label-chip)
    ├── api/                      # client.ts(getJson, sendJson, sendBlob, getBlob, ApiError, NetworkError, CSRF, 401 처리), auth.ts, items.ts, sources.ts, labels.ts, types.ts
    ├── components/               # ItemList.vue(상태별 화면), ItemCard.vue(기사 하나), HighlightedText.vue(검색어 강조), SearchBox.vue, SourceFilter.vue, SourceCard.vue(소스 하나), SourceForm.vue(등록/수정 폼), HtmlPreviewResult.vue(선택자 미리보기 결과), FeedDiscoveryResult.vue(피드 찾기 후보), LabelInput.vue(폼의 라벨 칩 입력), LabelFilter.vue(기사 목록의 라벨 칩 필터), BookmarkFilter.vue("즐겨찾기만" 토글), OpmlCandidateList.vue(OPML 후보 고르기·등록 상태)
    ├── composables/              # useItems.ts(기사 목록, 페이지, 요청 취소), useBookmarks.ts(별 버튼의 낙관적 갱신·기사별 요청), useNewItemsCheck.ts(새 기사 확인), usePolling.ts(탭이 보일 때만 주기 실행), useCollectionWatch.ts(소스 관리의 수집 결과 자동 확인), useSources.ts(소스 목록), useSourceActions.ts(행별 켜기/끄기·지금 수집), useHtmlPreview.ts(선택자 미리보기 요청·취소), useFeedDiscovery.ts(피드 찾기 요청·취소), useLabels.ts(라벨 목록), useOpmlImport.ts(OPML 파일 읽기 요청), useBulkRegister.ts(고른 후보 차례로 등록·중지), useOpmlExport.ts(OPML 내려받기), flash.ts(다음 화면에 한 번 보여 줄 안내), auth.ts(로그인 상태)
    ├── utils/                    # formatTime, formatInterval, sourceStatus, sourceForm(폼 값·PATCH 계산·오류 나누기), htmlSelectors(선택자 칸 정의·정리·비교), htmlPreview(미리보기 요청 만들기·비교·오류 나누기·요약), feedDiscovery(피드 찾기 칸 채우기·안내·오류 문구), remoteFailure(상대 사이트를 읽는 API의 오류 나누기), searchQuery(검색어 나누기·한도), labels(라벨 정리·규칙·비교, 주소의 라벨, 빈 목록 문구), highlight(강조 조각), query, url, redirect(로그인 뒤 돌아갈 주소), pageTitle(탭 제목), itemOrder(기사 정렬 순서 비교), displayUrl(한글 도메인 표시), punycode(RFC 3492 디코딩), opml(OPML 후보 규칙·문구), download(파일 이름 읽기·Blob 저장), formatWait (순수 함수)
    └── __tests__/                # App.spec.ts(메뉴 이동), support.ts(테스트 도우미: 가짜 fetch·서버, 예시 데이터, mountApp)
```
- 테스트 파일은 대상 폴더의 `__tests__/`에 둔다 (`components/__tests__/ItemCard.spec.ts`)
  - `create-vue` 설정이 이 경로를 기준으로 나뉘어 있다: 앱 타입 검사(`tsconfig.app.json`)에서 빼고, 테스트 타입 검사(`tsconfig.vitest.json`)와 Vitest 린트 규칙에만 넣는다
  - 테스트 도우미는 `*.spec.ts`가 아닌 이름(`support.ts`)으로 둔다. Vitest가 테스트로 실행하지 않는다

## 테스트
- 컴포넌트: 마운트해서 사용자가 보는 결과를 확인한다 (보이는 글자, 링크 속성, 상태별 화면). 내부 구현(변수 값)을 직접 검사하지 않는다
- API 호출은 실제 서버 없이 `fetch`를 가짜로 바꿔(`vi.stubGlobal`) 테스트한다. ProblemDetail 오류, 네트워크 오류도 테스트한다
  - 응답 순서가 중요한 테스트(늦게 온 응답, 처리 중 화면 등)는 `support.ts`의 `controllableFetch`로 응답 시점을 테스트가 정한다. 시간(`setTimeout`)으로 맞추지 않는다. 요청마다 `method`, `body`(JSON 파싱)도 남는다
  - 같은 경로에 GET·POST·PATCH가 섞이는 화면(등록/수정)은 `stubApi(handler)`로 메서드·경로를 보고 응답하고, 받은 요청(`calls`)을 확인한다
  - 라벨 목록(`GET /api/labels`)은 화면이 덤으로 부르는 요청이라 `stubApi`·`stubServer`가 기본으로 빈 목록을 답한다. 라벨이 필요한 테스트만 `labels` 응답을 정한다
- 파일 고르기: jsdom은 `input.files`를 바꿀 수 없어 `Object.defineProperty(input, 'files', { value: [file] })` 뒤 `change`를 보낸다. jsdom에는 `URL.createObjectURL`/`revokeObjectURL`이 없어 테스트에서 넣고, 저장(`saveBlob`)은 모듈을 `vi.spyOn`한다
- 현재 시각에 따라 표시가 바뀌는 테스트는 `vi.useFakeTimers({ now, toFake: ['Date'] })`로 `Date`만 고정한다 (타이머까지 바꾸면 `flushPromises` 등이 멈출 수 있다)
- 주기 실행(`usePolling`, 새 기사 알림, 수집 결과 자동 확인)은 `vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] })` + `vi.advanceTimersByTimeAsync`로 시간을 넘긴다. `Date`도 바꿔야 "마지막 확인에서 지난 시간"이 함께 흐르고, `setImmediate`(`flushPromises`가 씀)는 그대로 둔다
  - 탭 가림은 `vi.spyOn(document, 'visibilityState', 'get')`으로 값을 바꾸고 `visibilitychange`를 직접 보낸다(jsdom은 늘 `visible`)
  - jsdom은 `window.scrollTo`를 구현하지 않는다(부르면 오류를 찍음) → `vi.spyOn(window, 'scrollTo')`로 막고 부른 값을 확인
- `<select>`에서 `:value="null"` 옵션은 `value` 속성이 없어서 `setValue('')`로 고를 수 없다. 테스트에서는 `selectedIndex`를 바꾸고 `change`를 보낸다
- 화면(`views/`)과 주소 동작은 `support.ts`의 `mountApp(path)`로 실제 라우터(메모리 history)와 App 전체를 띄워 확인한다. 라우터를 가짜로 바꾸지 않는다
  - 기본은 `tester`로 로그인한 상태에서 시작한다(로그인 확인 요청 없음). 로그인 흐름은 `loggedInAs: null`로 "확인 전"에서 시작해 가짜 서버가 `GET /api/auth/me`에 답하게 한다
  - 포커스를 확인하려면 `attachToDocument: true`(문서에 붙임)로 띄우고 테스트 끝에 `unmount`
  - `mountApp`은 주소로 옮긴 **뒤** 그린다. 실제 앱(`main.ts`)은 그린 뒤 첫 이동이 끝나므로, 첫 이동에 따라 달라지는 동작(화면 이동 포커스)은 순서를 맞춘 테스트를 따로 둔다(`App.spec.ts`)
  - 화면을 옮기기 전 확인(`beforeEach`)은 비동기라, 첫 요청은 `router.push` 뒤에 나간다. `controllableFetch`로 첫 요청에 답하려면 먼저 `flushPromises()`
  - 링크만 그리는 작은 컴포넌트(`SourceCard`)는 `RouterLinkStub`으로 충분하다
- 보안 규칙도 테스트로 남긴다: `<script>`가 든 제목이 글자 그대로 보이는지, 링크에 `rel="noopener noreferrer"`가 있는지

### 실제 브라우저 테스트 (Playwright, `e2e/`, #33)
- **나누는 기준**: 규칙과 상태(주소 정리, 요청 내용, 오류 나누기, 보이는 문구)는 Vitest로. Playwright는 **jsdom이 흉내 내지 못하는 것만**: 브라우저가 보내기를 막는 것(`required`, `setCustomValidity`), 실제 주소창·뒤로 가기·새로 고침, 실제 쿠키(CSRF), 새 탭(`window.opener`·`referrer`), 포커스, `datalist`, 한글 입력(IME). 같은 것을 두 곳에서 테스트하지 않는다
  - 이유: 브라우저 테스트는 느리고(빌드 + 브라우저) 실패 원인을 찾기 어렵다. 규칙은 빠른 쪽에서 촘촘히, 브라우저는 "실제로 그렇게 동작하는지"만
- **가짜 API로 돌린다** (`e2e/support/fakeApi.ts`): 브라우저의 `/api` 요청을 `page.route`로 가로채 메모리 상태로 답한다. 백엔드·DB 없이 빠르고 결과가 늘 같다
  - 실제 백엔드로 되풀이하면 데이터가 꼬인다(기사 중복 판별이 전역, 같은 URL 소스는 409)
  - 계약(루트 `CLAUDE.md` "API 규칙", "API 인증")을 화면에 필요한 만큼만 흉내 낸다: 로그인 안 하면 401, CSRF 쿠키·헤더 검사(쿠키가 없으면 응답에 내려 줌, 로그인·로그아웃하면 새 토큰), ProblemDetail. 서버의 판단(검색 규칙, 정렬)은 흉내 내지 않는다(넣은 순서대로). 서버 규칙은 백엔드 테스트 몫
  - 가짜 데이터는 `src/api/types.ts`의 타입을 쓴다. 응답 타입이 바뀌면 가짜도 타입 검사에서 걸린다
  - 흉내 내는 API: 로그인·로그아웃·`me`, 기사 목록(소스·라벨·검색어·즐겨찾기로 거름, 커서는 위치), 즐겨찾기 넣기·빼기(없는 기사 404), 소스 목록·하나·등록(같은 URL 409)·수정, 라벨 목록. 입력 검증(400)·미리보기·피드 찾기·OPML 가져오기처럼 서버가 판단하는 응답은 테스트가 정한다
  - 올린 파일은 `ApiRequest.rawBody`(Buffer)로 바이트 그대로 확인하고, 파일 응답은 handler가 `file: {contentType, body}`로 정한다. 내려받기는 `page.waitForEvent('download')`
  - 테스트별 응답(오류, 느린 응답)은 `api.on(method, path, handler)`. 느린 응답은 handler가 테스트가 푸는 약속(`Promise.withResolvers`)을 기다리게 한다. 받은 요청은 `api.requests`/`requestsTo`로 확인
  - 가로채는 요청은 경로가 `/api/`로 시작하는 것만 고른다. 주소에 `/api/`가 들었는지로 고르면 개발 서버의 모듈 `/src/api/items.ts`도 걸린다
- 테스트마다 새 가짜 API가 붙는다(`e2e/support/fixtures.ts`의 `api`). 기본은 `tester`로 로그인한 상태. 데이터·로그인 상태를 정한 뒤 `page.goto`
  - `api`를 받지 않는 테스트에도 붙는다(`auto: true`). fixture는 받는 테스트에서만 만들어져서, 없으면 그 테스트의 요청이 `vite preview` 프록시로 실제 백엔드에 나간다
- **빌드 결과로 돌린다**: Playwright가 `npm run e2e:serve`(빌드 → `vite preview`, 포트 4174)를 띄운다. 배포될 모습에 가깝고 개발 서버 전용 도구(Vue DevTools)가 없다. 손으로 띄운 옛 빌드를 테스트하지 않도록 떠 있는 서버를 쓰지 않는다(포트가 차 있으면 실패)
- 요소는 **역할과 이름**으로 찾는다(`getByRole`, `getByLabel`). 사용자와 화면 낭독기가 보는 방식이라, 접근성 이름이 깨지면 테스트가 알려 준다. CSS 클래스·id는 다른 방법이 없을 때만
- 주기 실행은 `page.clock.install()`(`page.goto` 전에)로 시계를 바꾸고 `page.clock.runFor(ms)`로 넘긴다. 기다리지 않아도 1분 뒤를 볼 수 있다
- 기다릴 때 시간(`waitForTimeout`)을 쓰지 않는다. `expect(...)`가 조건이 맞을 때까지 기다린다
- "요청이 나가지 않았다"는 그 뒤에 나간 요청과 함께 확인한다(예: 막힌 뒤 고쳐서 보낸 요청이 첫 요청인지). 시간으로 기다려서 없음을 확인하지 않는다
- 한글 조합(IME)은 Chromium의 CDP로 만든다(`labels.spec.ts`): 확정한 글자는 `Input.insertText`, 조합 중인 글자는 `Input.imeSetComposition`, IME가 처리한 Enter는 `Input.dispatchKeyEvent`(`rawKeyDown`, 키 코드 229, 글자 없음)
  - `keyboard.press('Enter')`는 글자를 함께 보내 폼이 제출된다(실제 IME의 Enter는 제출하지 않음)
  - 앞 글자는 확정하고 마지막 글자만 조합 중으로 둔다. v-model은 조합 중 값을 옮기지 않아, 조합만 있으면 조합 중 Enter 처리를 빼도 아무것도 붙지 않아 테스트가 통과해 버린다
- `datalist`가 띄우는 제안 창은 페이지 밖이라 볼 수 없다. 입력 칸에 연결된 목록(`input.list.options`)의 값을 확인한다
- 새 테스트는 지키려는 코드를 잠깐 망가뜨려 실패하는지 확인한다(처음부터 통과하는 브라우저 테스트는 정말 잡는지 알 수 없다)
- Chromium만 쓴다(혼자 쓰는 앱). 실패한 테스트를 다시 돌리지 않는다(`retries: 0`, 가끔 실패하는 테스트가 가려지므로). trace는 끄고 실패 스크린샷만 남긴다(`test-results/`)
- 시간대·언어는 `Asia/Seoul`, `ko-KR`로 고정한다(시각 표시가 브라우저를 따름)

## 실행 방법
- 처음 한 번: `cd frontend` → `npm ci`
- 개발 서버: 백엔드를 먼저 띄운 뒤(`docker compose up -d`, `gradlew.bat bootRun`) `npm run dev`
  - 로그인: 아이디 `dev`, 비밀번호 `dev-password` (`bootRun` 계정, 루트 `build.gradle.kts`). http의 localhost(Vite 프록시)에서도 로그인된다. 백엔드를 다시 시작하면 다시 로그인
  - 기사가 없으면 루트 `http/sources.http`로 소스를 등록하면 1분 안에 수집된다
- 검사 (커밋 전, 이 순서로):
  1. `npm run format`: Prettier로 서식 정리 (파일을 고친다)
  2. `npm run lint`: oxlint → ESLint (고칠 수 있는 것은 고친다)
  3. `npm run test:unit -- --run`: 테스트 한 번 실행 (`--run` 없이는 감시 모드로 계속 돈다)
  4. `npm run build`: 타입 검사(`vue-tsc`, `e2e/` 포함)와 빌드를 함께 한다
  5. `npm run test:e2e`: 실제 브라우저 테스트. 빌드한 화면을 띄워 돌리므로 수십 초 걸린다
     - 처음 한 번 브라우저를 받는다: `npx playwright install chromium` (Linux에서 OS 패키지까지는 `--with-deps`)
     - 브라우저를 따로 설치해 둔 환경(버전이 다른 Playwright가 미리 받아 둔 Chromium 등)은 환경변수 `PLAYWRIGHT_CHROMIUM_PATH`에 실행 파일 경로를 준다
     - 실패 원인을 볼 때: `npm run test:e2e -- --trace on` 뒤 `npx playwright show-report`
- CI 검사 (#30, 루트 `.github/workflows/ci.yml`의 frontend job): `npm run check:format` → `npm run check:lint` → 테스트 → 빌드
  - `check:*`는 위 1·2와 같은 대상·설정에서 `--write`/`--fix`만 뺀 것이다. 파일을 고치지 않고 틀리면 실패한다. 고치는 스크립트(`format`/`lint`)를 CI에서 돌리면 고친 뒤 통과해 버려 잡지 못한다
    - `check:format`: `prettier --check` / `check:lint`: `oxlint .` → `eslint .` (`run-s`로 차례로. 앞이 실패하면 멈춤)
  - 하위 스크립트 이름은 `check-lint:oxlint`, `check-lint:eslint` (`check:lint:*`가 아님): `lint`가 `run-s "lint:*"`이듯 나중에 `check:*`를 한 번에 돌리는 스크립트를 만들면 `check:lint:*`도 그 패턴에 걸려 두 번 돈다
  - 위 1·2로 고친 뒤 커밋하면 CI 검사도 통과한다. 커밋 전에 고치지 않고 확인만 하려면 `check:*`를 직접 돌린다
  - 실제 브라우저 테스트는 따로 `e2e` job(#33): `npm ci` → `npx playwright install --with-deps chromium` → `npm run test:e2e`. frontend job과 나란히 돈다. 실패하면 보고서와 스크린샷을 artifact `e2e-report`(7일)로
- 브라우저로 확인할 때 화면 아래의 둥근 버튼은 개발 서버에서만 보이는 Vue DevTools다 (`vite-plugin-vue-devtools`, 빌드 결과에는 없음)

## 커밋/PR 규칙 (루트 규칙에 더해)
- 커밋 전: `frontend/`에서 위의 검사가 모두 통과해야 한다. 하나라도 실패하면 커밋하지 않고 결과를 보고한다. `format`/`lint`가 고친 파일도 함께 커밋한다
- PR 전: 최신 `main`에 rebase한 뒤 위 검사와 루트의 `./gradlew build`를 모두 확인한다. **프론트만 바꾼 PR도 마찬가지**
  - 이유: 다른 세션이 합친 작업과 겹치는 문제를 PR 전에 잡는다. 몇 분 더 걸리지만 `main`이 항상 빌드되는 상태로 유지된다
- 브랜치·커밋 종류는 루트 규칙과 같다. 화면 작업도 `feat/...`, 문서는 `docs/...`

## 현재 상태
- 완료:
  - 기사 목록 뷰어 1단계: `create-vue` 프로젝트 + Vite 프록시, 최신순 목록, "더 보기", 소스 필터, 로딩/빈 목록/오류 상태, 다크 모드
  - Vue Router + 선택한 소스를 주소(`?sourceId=`)에 유지 + 소스 관리 화면(읽기 전용 목록: 상태, 주기, 마지막/다음 수집, 마지막 오류)
  - 소스 켜기/끄기, 지금 수집 (행별 진행 중/오류/안내)
  - 소스 등록/수정 폼 (RSS 등록, 공통 칸 수정)
  - HTML 소스 선택자 설정 (#19 API): 등록·수정 폼의 선택자 칸, 소스 카드의 선택자 표시
  - 기사 검색 (#17 API): 검색어를 주소(`?q=`)에 유지, 소스 필터와 함께, 보내기 전 한도 확인, 검색어 강조
  - 로그인 (#62): 로그인 화면, 401이면 로그인으로(돌아올 주소 유지), CSRF 헤더, 로그아웃
  - HTML 선택자 미리보기 (#26): 등록·수정 폼에서 저장 전에 저장될 기사·건너뛸 기사 확인, 리다이렉트되면 최종 주소로 바꾸기
  - 소스 라벨 (#54): 폼의 라벨 입력, 소스 카드·기사 카드의 라벨, 기사 목록의 라벨 필터(`?label=`)
  - 실제 브라우저 테스트 (#33): Playwright + 가짜 API. 로그인, 기사 목록, 소스 등록/수정 폼, 라벨 입력, 선택자 미리보기, 화면 이동
  - 화면 이동 시 탭 제목과 포커스, 본문으로 건너뛰기 (#31)
  - 기사 목록의 새 기사 알림 (#32)
  - 소스 관리의 수집 결과 자동 확인 (#89)
  - 소스 URL의 한글 도메인을 한글로 표시 (#36)
  - 기사 즐겨찾기: 별 버튼, "즐겨찾기만" 보기 (#94)
  - 소스 등록 폼에서 사이트 주소로 피드 찾기 (#98)
  - OPML 가져오기(후보 고르기, 차례로 등록·중지)·내보내기 (#104)
- 배포: 화면은 백엔드 이미지 하나에 함께 들어간다(Dockerfile 다단계 빌드에서 `npm ci` + `npm run build`, Node `lts`). 화면 빌드에 필요한 Node 버전이 바뀌면 `Dockerfile`도 확인 (루트 `CLAUDE.md` "배포")
- 다음 작업은 GitHub Issues (라벨 `frontend`). 지금 열린 프론트엔드 이슈는 없다. #28 첫 배포는 사용자 몫
  - 검색 결과 개수는 API에 없다. keyset 방식이라 개수를 세려면 쿼리가 하나 더 든다. 필요해지면 백엔드 세션에 요청
