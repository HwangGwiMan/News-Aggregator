import { getJson, sendJson } from './client'
import type { ItemPageResponse } from './types'

export interface ItemQuery {
  /** 이 소스의 기사만. null이면 전체 */
  sourceId?: number | null
  /** 검색어 (공백으로 나눈 단어가 모두 제목이나 요약에 든 기사). null이면 검색하지 않음 */
  q?: string | null
  /** 이 라벨이 붙은 소스(꺼진 소스 포함)의 기사. null이면 전체 */
  label?: string | null
  /** true면 즐겨찾기한 기사만. false·null이면 조건 없음 */
  bookmarked?: boolean | null
  /** 앞 페이지 응답의 nextCursor. null이면 첫 페이지 */
  cursor?: string | null
  /** 1~100. 생략하면 서버 기본값(20) */
  size?: number
}

/** GET /api/items: 표시 시각 최신순 기사 목록 한 페이지 */
export function fetchItems(query: ItemQuery = {}, signal?: AbortSignal): Promise<ItemPageResponse> {
  return getJson<ItemPageResponse>(
    '/api/items',
    {
      sourceId: query.sourceId,
      q: query.q,
      label: query.label,
      // 조건이 없으면 보내지 않는다 (false를 보내도 서버는 조건 없음으로 보지만 주소가 길어질 뿐)
      bookmarked: query.bookmarked ? 'true' : null,
      cursor: query.cursor,
      size: query.size,
    },
    signal,
  )
}

/**
 * PUT /api/items/{id}/bookmark: 즐겨찾기에 넣는다 (204). 이미 즐겨찾기여도 204(멱등), 없는 기사는 404.
 * "즐겨찾기 상태로 만든다"는 뜻이라 같은 요청을 다시 보내도 오류가 아니다.
 */
export function bookmarkItem(id: number, signal?: AbortSignal): Promise<void> {
  return sendJson<void>('PUT', `/api/items/${id}/bookmark`, undefined, signal)
}

/** DELETE /api/items/{id}/bookmark: 즐겨찾기에서 뺀다 (204). 즐겨찾기가 아니어도 204, 없는 기사는 404 */
export function unbookmarkItem(id: number, signal?: AbortSignal): Promise<void> {
  return sendJson<void>('DELETE', `/api/items/${id}/bookmark`, undefined, signal)
}
