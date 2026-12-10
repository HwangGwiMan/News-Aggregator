// 백엔드 응답 타입. 이름과 필드는 백엔드 dto record(src/main/java/.../dto/)와 맞춘다.
// 시각은 모두 UTC ISO-8601 문자열이다(예: "2026-12-04T01:00:00Z"). 시간대 변환은 화면에서 한다.

/** ItemResponse.SourceRef */
export interface SourceRef {
  id: number
  name: string
}

/** 기사 하나 (ItemResponse) */
export interface ItemResponse {
  id: number
  title: string
  /** 원문 링크(원본 URL) */
  url: string
  summary: string | null
  author: string | null
  /** 피드의 발행 시각. 피드에 없으면 null */
  publishedAt: string | null
  /** 수집 시각 */
  collectedAt: string
  /** 정렬 기준이자 화면에 보여 줄 시각 (발행 시각, 없으면 수집 시각) */
  displayAt: string
  /** 즐겨찾기했는지 (#93). 라벨과 달리 기사마다 다른 값이라 기사에 실려 온다 */
  bookmarked: boolean
  source: SourceRef
}

/** 기사 목록 한 페이지 (ItemPageResponse) */
export interface ItemPageResponse {
  items: ItemResponse[]
  /** 다음 페이지 요청에 그대로 보낼 값. 마지막 페이지면 null. 안을 열어 보지 않는다 */
  nextCursor: string | null
}

/** SourceType enum */
export type SourceType = 'RSS' | 'HTML' | 'API'

/**
 * HTML 소스의 CSS 선택자 설정 (HtmlSelectorsDto). itemSelector만 필수이고, 나머지는 null이면 기본값을 쓴다.
 * 등록/수정 요청과 응답이 같은 모양이다.
 */
export interface HtmlSelectors {
  itemSelector: string
  linkSelector: string | null
  titleSelector: string | null
  summarySelector: string | null
  publishedAtSelector: string | null
  /** 발행 시각에 시간대가 없을 때 쓸 시간대 (예: Asia/Seoul) */
  timeZone: string | null
}

/** 소스 (SourceResponse) */
export interface SourceResponse {
  id: number
  name: string
  type: SourceType
  url: string
  /** HTML 소스만 있고 다른 유형은 null */
  html: HtmlSelectors | null
  /** 사용자가 붙인 라벨. 이름순, 없으면 [] */
  labels: string[]
  enabled: boolean
  fetchIntervalMinutes: number
  nextFetchAt: string
  lastFetchedAt: string | null
  consecutiveFailures: number
  lastError: string | null
  createdAt: string
  updatedAt: string
}

/** 소스 등록 요청 (SourceCreateRequest, POST) */
export interface SourceCreateRequest {
  name: string
  type: SourceType
  url: string
  /** 생략하면 30분 */
  fetchIntervalMinutes?: number
  /** HTML이면 필수, 다른 유형이면 보내지 않는다 */
  html?: HtmlSelectors
  /** 생략하면 없음. 서버가 공백을 정리하고 같은 이름은 하나로 저장한다 */
  labels?: string[]
}

/** 소스 부분 수정 요청 (SourceUpdateRequest, PATCH). 보낸 필드만 바뀌고 빠진 필드는 그대로다. 유형은 바꿀 수 없다 */
export interface SourceUpdateRequest {
  name?: string
  url?: string
  fetchIntervalMinutes?: number
  enabled?: boolean
  /** 보내면 설정 전체를 바꾼다 (HTML 소스만) */
  html?: HtmlSelectors
  /** 보내면 전체를 바꾼다. [] = 모두 지움 */
  labels?: string[]
}

/** 검증 실패 시 틀린 필드 하나 (ApiExceptionHandler) */
export interface FieldViolation {
  field: string
  message: string
}

/** 오류 응답 (RFC 9457 ProblemDetail, application/problem+json). 모든 필드가 있다고 보장되지는 않는다 */
export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  instance?: string
  errors?: FieldViolation[]
}

/** 로그인한 사용자 (CurrentUserResponse). 아이디는 서버 설정에 적은 그대로 온다 */
export interface CurrentUserResponse {
  username: string
}

/** 로그인 요청 (LoginRequest). 둘 다 필수, 200자 이하 */
export interface LoginRequest {
  username: string
  password: string
}

/** HTML 선택자 미리보기 요청 (HtmlPreviewRequest). 등록 요청의 url, html과 같은 검증을 쓴다 */
export interface HtmlPreviewRequest {
  url: string
  html: HtmlSelectors
}

/** 미리보기에서 저장될 기사 하나 (HtmlPreviewResponse.Article). 값은 서버 Normalizer가 정리한 그대로다 */
export interface HtmlPreviewArticle {
  /** 선택자에 맞은 요소 중 몇 번째인지 (1부터) */
  position: number
  title: string
  url: string
  summary: string | null
  /** 읽지 못했으면 null (저장되면 수집 시각으로 대신 보인다) */
  publishedAt: string | null
}

/** 미리보기에서 건너뛸 기사 하나 (HtmlPreviewResponse.Skipped) */
export interface HtmlPreviewSkipped {
  position: number
  /** 꺼낸 링크, 없으면 null */
  url: string | null
  /** 건너뛰는 이유 (예: "제목 없음") */
  reason: string
}

/**
 * HTML 선택자 미리보기 결과 (HtmlPreviewResponse). 실제 수집과 같은 단계를 거친 "저장될 모습"이고 저장은 하지 않는다.
 * articles, skipped는 각각 앞의 일부(20개)만 오고 전체 수는 articleCount, skippedCount로 온다.
 */
export interface HtmlPreviewResponse {
  /** 리다이렉트됐으면 실제로 받은 주소, 아니면 null */
  finalUrl: string | null
  /** 기사 선택자에 맞은 요소 수. 수집은 이 중 앞의 maxItems개만 한다 */
  matchedCount: number
  maxItems: number
  articleCount: number
  articles: HtmlPreviewArticle[]
  skippedCount: number
  skipped: HtmlPreviewSkipped[]
}

/** 피드 찾기 요청 (FeedDiscoveryRequest). 사이트 주소나 피드 주소. 검증은 등록의 url과 같다 */
export interface FeedDiscoveryRequest {
  url: string
}

/** 피드 형식 (FeedDiscoveryResponse.FeedType). 둘 다 RSS 소스로 등록한다 */
export type FeedType = 'RSS' | 'ATOM'

/** 찾은 피드 후보 하나 (FeedDiscoveryResponse.Feed) */
export interface DiscoveredFeed {
  /** 등록 요청의 url에 그대로 넣을 수 있는 형태(공백 제거, 한글 도메인은 punycode). 넣은 주소가 피드 자체면 넣은 주소 */
  url: string
  /** 사이트가 알려 준 제목(소스 이름 최대 길이 100자로 잘려 옴), 없으면 null */
  title: string | null
  type: FeedType
  /** 같은 URL로 이미 등록된 소스의 id, 없으면 null */
  registeredSourceId: number | null
}

/**
 * 피드 찾기 결과 (FeedDiscoveryResponse, POST /api/sources/feed-discovery). 저장하지 않는다.
 * 후보가 없으면 feeds가 빈 목록(사이트가 피드를 알려 주지 않음). 최대 20개, 페이지에 적힌 순서
 */
export interface FeedDiscoveryResponse {
  /** 리다이렉트됐으면 실제로 받은 주소, 아니면 null (미리보기와 같은 규칙) */
  finalUrl: string | null
  feeds: DiscoveredFeed[]
}

/** OPML 가져오기의 후보 하나 (OpmlImportResponse.Feed) */
export interface OpmlFeed {
  /** 등록과 같은 모양(공백 제거, 한글 도메인 punycode). 그대로 등록 요청에 쓴다 */
  url: string
  /** 파일의 title(없으면 text)을 다듬은 이름. 100자 이하. 없으면 null(화면이 채운다) */
  name: string | null
  /** 감싼 폴더·category에서 꺼낸 라벨. 등록 규칙에 맞는 것만, 최대 10개 */
  labels: string[]
  /** 같은 URL로 이미 등록된 소스의 id. 없으면 null */
  registeredSourceId: number | null
}

/** OPML 가져오기에서 건너뛴 항목 (OpmlImportResponse.Skipped). 피드 주소가 있지만 등록할 수 없는 것 */
export interface OpmlSkipped {
  title: string | null
  /** 파일에 적힌 주소 (앞뒤 공백만 지움). 링크로 만들지 않는다 */
  xmlUrl: string
  reason: string
}

/** OPML 가져오기 결과 (OpmlImportResponse, POST /api/sources/opml-import). 저장하지 않는다. 둘 다 파일 순서 */
export interface OpmlImportResponse {
  feeds: OpmlFeed[]
  skipped: OpmlSkipped[]
}

/** 라벨 하나와 그 라벨이 붙은 소스 수 (LabelResponse, GET /api/labels). 꺼진 소스도 센다 */
export interface LabelResponse {
  name: string
  /** 1 이상 (아무 소스에도 없는 라벨은 목록에 나오지 않는다) */
  sourceCount: number
}
