import { getJson, sendJson } from './client'
import type {
  FeedDiscoveryRequest,
  FeedDiscoveryResponse,
  HtmlPreviewRequest,
  HtmlPreviewResponse,
  SourceCreateRequest,
  SourceResponse,
  SourceUpdateRequest,
} from './types'

/** GET /api/sources: 전체 소스 목록 (꺼진 소스 포함) */
export function fetchSources(signal?: AbortSignal): Promise<SourceResponse[]> {
  return getJson<SourceResponse[]>('/api/sources', {}, signal)
}

/** GET /api/sources/{id}: 소스 하나. 없으면 404(ApiError) */
export function fetchSource(id: number, signal?: AbortSignal): Promise<SourceResponse> {
  return getJson<SourceResponse>(`/api/sources/${id}`, {}, signal)
}

/** POST /api/sources (201): 등록한 소스를 돌려받는다. URL이 이미 있으면 409 */
export function createSource(request: SourceCreateRequest): Promise<SourceResponse> {
  return sendJson<SourceResponse>('POST', '/api/sources', request)
}

/** PATCH /api/sources/{id}: 보낸 필드만 바꾸고, 바뀐 소스 전체를 돌려받는다 */
export function updateSource(
  id: number,
  patch: SourceUpdateRequest,
  signal?: AbortSignal,
): Promise<SourceResponse> {
  return sendJson<SourceResponse>('PATCH', `/api/sources/${id}`, patch, signal)
}

/**
 * POST /api/sources/{id}/fetch-now (202): 다음 수집 시각을 지금으로 당긴다.
 * 실제 수집은 백엔드 Dispatcher가 1분 안에 한다. 꺼진 소스는 당겨도 수집하지 않는다.
 */
export function requestFetchNow(id: number, signal?: AbortSignal): Promise<SourceResponse> {
  return sendJson<SourceResponse>('POST', `/api/sources/${id}/fetch-now`, undefined, signal)
}

/**
 * POST /api/sources/html-preview (200): 이 주소·선택자로 무엇이 수집되는지 저장하지 않고 본다.
 * 서버가 요청 안에서 상대 사이트를 읽으므로 수 초 걸릴 수 있다.
 * 오류: 400(검증, errors), 422(입력을 고쳐야 함), 502(상대 사이트에서 받지 못함, 본문 있는 ProblemDetail)
 */
export function previewHtml(
  request: HtmlPreviewRequest,
  signal?: AbortSignal,
): Promise<HtmlPreviewResponse> {
  return sendJson<HtmlPreviewResponse>('POST', '/api/sources/html-preview', request, signal)
}

/**
 * POST /api/sources/feed-discovery (200): 사이트 주소로 RSS·Atom 피드 후보를 찾는다. 저장하지 않는다.
 * 서버가 요청 안에서 상대 사이트를 읽으므로(robots.txt + 페이지) 수 초 걸릴 수 있다.
 * 오류는 미리보기와 같은 기준: 400(검증, errors), 422(입력을 고쳐야 함), 502(상대 사이트에서 받지 못함, 본문 있음)
 */
export function discoverFeeds(
  request: FeedDiscoveryRequest,
  signal?: AbortSignal,
): Promise<FeedDiscoveryResponse> {
  return sendJson<FeedDiscoveryResponse>('POST', '/api/sources/feed-discovery', request, signal)
}
