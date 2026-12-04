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
- 테스트: Vitest + Vue Test Utils (jsdom)
- 코드 검사: ESLint + Prettier (`create-vue` 기본 설정)
- 패키지 관리: npm. `package-lock.json`을 커밋하고, 설치는 `npm ci`로 해서 모두 같은 버전을 쓴다
- Node.js: LTS 권장 (지금 26). 최소 버전은 `package.json`의 `engines` (`create-vue` 기본값)
  - npm 10.9(Node 22 기본)에서는 lockfile 없이 처음 설치할 때 npm 자체 오류(`Cannot read properties of null (reading 'edgesOut')`)가 난 적이 있다. lockfile이 있는 `npm ci`는 문제없다. 의존성을 추가·갱신할 때는 npm 11 이상을 쓴다
- 처음에는 넣지 않는 것 (필요해지면 그때 결정):
  - Vue Router: 화면이 기사 목록 하나뿐이다. 소스 관리 화면 등 두 번째 화면이 생기면 추가
  - Pinia: 여러 컴포넌트가 함께 쓰는 상태가 아직 없다. 컴포저블(`useXxx`)로 충분
  - axios: `fetch`로 충분하다. 공통 처리는 `src/api/client.ts` 한 곳에 둔다
  - UI 라이브러리/CSS 프레임워크: 화면이 작아서 컴포넌트별 `<style scoped>`로 시작

## API 사용 규칙
- 호출은 모두 `src/api/`를 거친다. 컴포넌트에서 `fetch`를 직접 부르지 않는다 (오류 처리와 타입을 한 곳에서 관리)
- 응답 타입(`src/api/types.ts`)은 백엔드 dto와 이름·필드를 맞춘다 (`ItemResponse`, `ItemPageResponse`, `SourceResponse`). null이 올 수 있는 필드는 `| null`로 적는다
- 시각은 UTC ISO-8601 문자열로 온다. 화면에 보일 때만 브라우저 시간대로 바꾼다 (`Intl.DateTimeFormat`)
- 오류 응답은 모두 ProblemDetail(`application/problem+json`): `title`, `status`, `detail`, 검증 실패면 `errors: [{field, message}]`
  - `client.ts`가 2xx가 아닌 응답을 `ApiError`(status, problem, errors)로 바꿔 던진다. 화면은 메시지(`detail`)를 보여 준다 (`describeError`)
  - 응답을 못 받으면(네트워크 끊김) `NetworkError`. 본문 없는 502/503/504도 앞단 프록시(개발 중에는 Vite)가 백엔드에 닿지 못한 것이므로 "서버에 연결할 수 없음"으로 안내한다
  - 예상하지 못한 오류(코드 버그 등)는 내부 메시지를 화면에 그대로 보여 주지 않는다
  - 취소한 요청(AbortController)은 오류가 아니므로 보여 주지 않는다
- 기사 목록 (`GET /api/items?sourceId=&cursor=&size=`):
  - `nextCursor`는 **열어 보지 않는 값**이다. 받은 그대로 다음 요청의 `cursor`로 보낸다. `null`이면 마지막 페이지
  - 정렬은 서버가 정한다 (표시 시각 최신순). 화면에서 다시 정렬하지 않는다
  - 같은 기사가 두 번 오지 않는 것이 keyset 페이지 나누기의 약속이지만, 화면은 `id`로 한 번 더 걸러 혹시 겹쳐도 깨지지 않게 한다
  - 다음 페이지는 **"더 보기" 버튼**으로 불러온다 (구현·테스트가 단순하고 키보드로도 쓸 수 있다. 스크롤 끝 자동 불러오기는 필요하면 버튼 위에 덧붙인다)
  - 필터를 바꾸면 진행 중인 요청을 취소하고 첫 페이지부터 다시 불러온다. 늦게 도착한 이전 응답은 버린다 (`useItems`)
- 소스 필터 목록은 `GET /api/sources`. 이름순이고 꺼진 소스도 "(꺼짐)"을 붙여 보여 준다 (그동안 수집한 기사가 있으므로)
  - 소스 목록을 못 불러와도 기사 목록("전체")은 그대로 보여 준다

## 화면 규칙
- 보안
  - 서버에서 온 문자열(`title`, `summary`, `author`, 소스 이름 등)은 `{{ }}`로만 출력한다. **`v-html` 금지** (수집한 외부 글이므로 스크립트가 섞여 있을 수 있다)
  - 원문 링크는 `target="_blank" rel="noopener noreferrer"`. 열린 페이지가 `window.opener`로 이 화면을 조작하지 못하게 한다
  - 링크 주소는 `item.url`(원본)을 쓴다. `canonical_url`은 중복 판별용이라 응답에 없다
  - http/https가 아닌 주소(`javascript:` 등)는 링크로 만들지 않는다 (`utils/url.ts`의 `safeHttpUrl`). Vue는 `:href` 값을 걸러 주지 않는다
- 시각 표시: `displayAt`을 보여 준다. `publishedAt`이 null이면(수집 시각으로 대체된 경우) "수집" 표시를 붙여 구분한다
- 요약(`summary`)은 길이 제한 없이 오므로 화면에서 3줄로 제한한다 (CSS `line-clamp`)
- 제목은 `word-break: keep-all`: 한국어 단어 중간에서 줄이 바뀌지 않게 한다
- 색은 `assets/main.css`의 CSS 변수로만 쓴다. 다크 모드(`prefers-color-scheme`)는 변수 값만 바꾼다
- 로딩 중, 빈 목록, 오류 상태를 각각 보여 준다. 오류가 나면 다시 시도할 수 있게 한다

## 코드 작성 규칙
- 컴포넌트는 `<script setup lang="ts">`. 컴포넌트 파일 이름은 PascalCase (`ItemList.vue`)
- 데이터 가져오기와 상태(로딩, 오류, 다음 커서)는 컴포저블(`src/composables/useXxx.ts`)에 두고, 컴포넌트는 표시에 집중한다
- 표시용 변환(시각 포맷 등)은 `src/utils/`의 순수 함수로 두고 단위 테스트한다
- npm 스크립트는 Windows에서도 돌아가게 쓴다 (`rm -rf`, `&&` 연결 셸 문법 등 bash 전용 명령 금지)

## 구조
```
frontend/
├── CLAUDE.md
├── package.json, package-lock.json, vite.config.ts, vitest.config.ts, tsconfig*.json
├── eslint.config.ts, .oxlintrc.json, .prettierrc.json, .gitignore
├── index.html
└── src/
    ├── main.ts, App.vue          # App: 소스 필터 + 기사 목록 연결
    ├── assets/main.css           # 색 변수, 기본 글꼴
    ├── api/                      # client.ts(getJson, ApiError, NetworkError), items.ts, sources.ts, types.ts
    ├── components/               # ItemList.vue(상태별 화면), ItemCard.vue(기사 하나), SourceFilter.vue
    ├── composables/              # useItems.ts(목록 상태, 페이지, 요청 취소)
    ├── utils/                    # formatTime.ts, url.ts (순수 함수)
    └── __tests__/                # App.spec.ts, support.ts(테스트 도우미: 가짜 fetch, 예시 데이터)
```
- 테스트 파일은 대상 폴더의 `__tests__/`에 둔다 (`components/__tests__/ItemCard.spec.ts`)
  - `create-vue` 설정이 이 경로를 기준으로 나뉘어 있다: 앱 타입 검사(`tsconfig.app.json`)에서 빼고, 테스트 타입 검사(`tsconfig.vitest.json`)와 Vitest 린트 규칙에만 넣는다
  - 테스트 도우미는 `*.spec.ts`가 아닌 이름(`support.ts`)으로 둔다. Vitest가 테스트로 실행하지 않는다

## 테스트
- 컴포넌트: 마운트해서 사용자가 보는 결과를 확인한다 (보이는 글자, 링크 속성, 상태별 화면). 내부 구현(변수 값)을 직접 검사하지 않는다
- API 호출은 실제 서버 없이 `fetch`를 가짜로 바꿔(`vi.stubGlobal`) 테스트한다. ProblemDetail 오류, 네트워크 오류도 테스트한다
  - 응답 순서가 중요한 테스트(늦게 온 응답 등)는 `support.ts`의 `controllableFetch`로 응답 시점을 테스트가 정한다. 시간(`setTimeout`)으로 맞추지 않는다
- `<select>`에서 `:value="null"` 옵션은 `value` 속성이 없어서 `setValue('')`로 고를 수 없다. 테스트에서는 `selectedIndex`를 바꾸고 `change`를 보낸다
- 보안 규칙도 테스트로 남긴다: `<script>`가 든 제목이 글자 그대로 보이는지, 링크에 `rel="noopener noreferrer"`가 있는지

## 실행 방법
- 처음 한 번: `cd frontend` → `npm ci`
- 개발 서버: 백엔드를 먼저 띄운 뒤(`docker compose up -d`, `gradlew.bat bootRun`) `npm run dev`
  - 기사가 없으면 루트 `http/sources.http`로 소스를 등록하면 1분 안에 수집된다
- 검사 (커밋 전, 이 순서로):
  1. `npm run format`: Prettier로 서식 정리 (파일을 고친다)
  2. `npm run lint`: oxlint → ESLint (고칠 수 있는 것은 고친다)
  3. `npm run test:unit -- --run`: 테스트 한 번 실행 (`--run` 없이는 감시 모드로 계속 돈다)
  4. `npm run build`: 타입 검사(`vue-tsc`)와 빌드를 함께 한다
- 브라우저로 확인할 때 화면 아래의 둥근 버튼은 개발 서버에서만 보이는 Vue DevTools다 (`vite-plugin-vue-devtools`, 빌드 결과에는 없음)

## 커밋/PR 규칙 (루트 규칙에 더해)
- 커밋 전: `frontend/`에서 위의 검사가 모두 통과해야 한다. 하나라도 실패하면 커밋하지 않고 결과를 보고한다. `format`/`lint`가 고친 파일도 함께 커밋한다
- PR 전: 최신 `main`에 rebase한 뒤 위 검사와 루트의 `./gradlew build`를 모두 확인한다. **프론트만 바꾼 PR도 마찬가지**
  - 이유: 다른 세션이 합친 작업과 겹치는 문제를 PR 전에 잡는다. 몇 분 더 걸리지만 `main`이 항상 빌드되는 상태로 유지된다
- 브랜치·커밋 종류는 루트 규칙과 같다. 화면 작업도 `feat/...`, 문서는 `docs/...`

## 현재 상태
- 완료:
  - 기사 목록 뷰어 1단계: `create-vue` 프로젝트 + Vite 프록시, 최신순 목록, "더 보기", 소스 필터, 로딩/빈 목록/오류 상태, 다크 모드
- 다음 작업 후보 (미정):
  - 소스 관리 화면 (`/api/sources` 등록/수정/켜기·끄기/지금 수집, 수집 상태). 이때 Vue Router 도입
  - 기사 검색 (백엔드 API가 생기면)
  - 선택한 소스를 주소(`?sourceId=`)에 남겨 새로 고침·공유해도 유지
- 나중에 정할 것:
  - 배포 방식: Spring 정적 리소스로 넣어 jar 하나로 배포 vs 따로 배포 (`./gradlew build`에 프론트 빌드를 묶을지도 이때 결정. 정해지면 백엔드 세션에 요청)
