import { getJson, sendJson } from './client'
import type { SourceResponse, SourceUpdateRequest } from './types'

/** GET /api/sources: 전체 소스 목록 (꺼진 소스 포함) */
export function fetchSources(signal?: AbortSignal): Promise<SourceResponse[]> {
  return getJson<SourceResponse[]>('/api/sources', {}, signal)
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
