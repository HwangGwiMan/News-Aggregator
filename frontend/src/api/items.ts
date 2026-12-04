import { getJson } from './client'
import type { ItemPageResponse } from './types'

export interface ItemQuery {
  /** 이 소스의 기사만. null이면 전체 */
  sourceId?: number | null
  /** 앞 페이지 응답의 nextCursor. null이면 첫 페이지 */
  cursor?: string | null
  /** 1~100. 생략하면 서버 기본값(20) */
  size?: number
}

/** GET /api/items: 표시 시각 최신순 기사 목록 한 페이지 */
export function fetchItems(query: ItemQuery = {}, signal?: AbortSignal): Promise<ItemPageResponse> {
  return getJson<ItemPageResponse>(
    '/api/items',
    { sourceId: query.sourceId, cursor: query.cursor, size: query.size },
    signal,
  )
}
