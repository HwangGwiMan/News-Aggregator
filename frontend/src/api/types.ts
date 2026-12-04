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

/** 소스 (SourceResponse) */
export interface SourceResponse {
  id: number
  name: string
  type: SourceType
  url: string
  enabled: boolean
  fetchIntervalMinutes: number
  nextFetchAt: string
  lastFetchedAt: string | null
  consecutiveFailures: number
  lastError: string | null
  createdAt: string
  updatedAt: string
}

/** 소스 부분 수정 요청 (SourceUpdateRequest, PATCH). 보낸 필드만 바뀌고 빠진 필드는 그대로다 */
export interface SourceUpdateRequest {
  name?: string
  url?: string
  fetchIntervalMinutes?: number
  enabled?: boolean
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
