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
- Node.js: LTS (최소 버전은 `package.json`의 `engines`에 적는다)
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
  - `client.ts`가 2xx가 아닌 응답을 `ApiError`(status, detail, errors)로 바꿔 던진다. 화면은 `detail`을 보여 준다
  - 네트워크 오류(서버 꺼짐 등)는 따로 구분해 "서버에 연결할 수 없음"으로 보여 준다
- 기사 목록 (`GET /api/items?sourceId=&cursor=&size=`):
  - `nextCursor`는 **열어 보지 않는 값**이다. 받은 그대로 다음 요청의 `cursor`로 보낸다. `null`이면 마지막 페이지
  - 정렬은 서버가 정한다 (표시 시각 최신순). 화면에서 다시 정렬하지 않는다
  - 같은 기사가 두 번 오지 않는 것이 keyset 페이지 나누기의 약속이지만, 화면은 `id`를 key로 써서 혹시 겹쳐도 깨지지 않게 한다
- 소스 필터 목록은 `GET /api/sources` (꺼진 소스 포함. 표시 방법은 화면에서 결정)

## 화면 규칙
- 보안
  - 서버에서 온 문자열(`title`, `summary`, `author`, 소스 이름 등)은 `{{ }}`로만 출력한다. **`v-html` 금지** (수집한 외부 글이므로 스크립트가 섞여 있을 수 있다)
  - 원문 링크는 `target="_blank" rel="noopener noreferrer"`. 열린 페이지가 `window.opener`로 이 화면을 조작하지 못하게 한다
  - 링크 주소는 `item.url`(원본)을 쓴다. `canonical_url`은 중복 판별용이라 응답에 없다
- 시각 표시: `displayAt`을 보여 준다. `publishedAt`이 null이면(수집 시각으로 대체된 경우) "수집" 표시를 붙여 구분한다
- 요약(`summary`)은 길이 제한 없이 오므로 화면에서 줄 수를 제한한다 (CSS `line-clamp`)
- 로딩 중, 빈 목록, 오류 상태를 각각 보여 준다. 오류가 나면 다시 시도할 수 있게 한다

## 코드 작성 규칙
- 컴포넌트는 `<script setup lang="ts">`. 컴포넌트 파일 이름은 PascalCase (`ItemList.vue`)
- 데이터 가져오기와 상태(로딩, 오류, 다음 커서)는 컴포저블(`src/composables/useXxx.ts`)에 두고, 컴포넌트는 표시에 집중한다
- 표시용 변환(시각 포맷 등)은 `src/utils/`의 순수 함수로 두고 단위 테스트한다
- npm 스크립트는 Windows에서도 돌아가게 쓴다 (`rm -rf`, `&&` 연결 셸 문법 등 bash 전용 명령 금지)

## 구조 (예정)
```
frontend/
├── CLAUDE.md
├── package.json, package-lock.json, vite.config.ts, tsconfig*.json
├── index.html
└── src/
    ├── main.ts, App.vue
    ├── api/          # client.ts(fetch + ApiError), items.ts, sources.ts, types.ts
    ├── components/   # 화면 조각 (ItemList.vue, ItemCard.vue, SourceFilter.vue 등)
    ├── composables/  # useItems.ts 등 상태와 데이터 가져오기
    └── utils/        # 순수 함수 (시각 포맷 등)
```
- 테스트 파일은 대상 옆에 둔다 (`ItemCard.spec.ts`). 찾기 쉽고, 파일을 옮길 때 함께 옮겨진다

## 테스트
- 컴포넌트: 마운트해서 사용자가 보는 결과를 확인한다 (보이는 글자, 링크 속성, 상태별 화면). 내부 구현(변수 값)을 직접 검사하지 않는다
- API 호출은 실제 서버 없이 `fetch`를 가짜로 바꿔(`vi.stubGlobal`) 테스트한다. ProblemDetail 오류, 네트워크 오류도 테스트한다
- 보안 규칙도 테스트로 남긴다: `<script>`가 든 제목이 글자 그대로 보이는지, 링크에 `rel="noopener noreferrer"`가 있는지

## 실행 방법
- 처음 한 번: `cd frontend` → `npm ci`
- 개발 서버: 백엔드를 먼저 띄운 뒤(`docker compose up -d`, `gradlew.bat bootRun`) `npm run dev`
  - 기사가 없으면 루트 `http/sources.http`로 소스를 등록하면 1분 안에 수집된다
- 검사: `npm run lint`, `npm run type-check`, `npm run test:unit -- --run`, `npm run build`

## 커밋/PR 규칙 (루트 규칙에 더해)
- 커밋 전: `frontend/`에서 위의 검사 네 가지가 모두 통과해야 한다. 하나라도 실패하면 커밋하지 않고 결과를 보고한다
- PR 전: 최신 `main`에 rebase한 뒤 위 검사와 루트의 `./gradlew build`를 모두 확인한다. **프론트만 바꾼 PR도 마찬가지**
  - 이유: 다른 세션이 합친 작업과 겹치는 문제를 PR 전에 잡는다. 몇 분 더 걸리지만 `main`이 항상 빌드되는 상태로 유지된다
- 브랜치·커밋 종류는 루트 규칙과 같다. 화면 작업도 `feat/...`, 문서는 `docs/...`

## 현재 상태
- 완료: 없음 (이 문서만 있음)
- 다음 작업: 기사 목록 뷰어 1단계
  - `create-vue`로 프로젝트 생성 + Vite 프록시 설정
  - 최신순 목록, 다음 페이지 불러오기, 소스 필터, 로딩/빈 목록/오류 상태
- 나중에 정할 것:
  - 다음 페이지를 불러오는 방식: 스크롤 끝에서 자동(IntersectionObserver) vs "더 보기" 버튼
  - 배포 방식: Spring 정적 리소스로 넣어 jar 하나로 배포 vs 따로 배포 (`./gradlew build`에 프론트 빌드를 묶을지도 이때 결정. 정해지면 백엔드 세션에 요청)
