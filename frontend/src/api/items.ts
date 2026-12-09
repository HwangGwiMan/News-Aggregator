import { getJson } from './client'
import type { ItemPageResponse } from './types'

export interface ItemQuery {
  /** 이 소스의 기사만. null이면 전체 */
  sourceId?: number | null
  /** 검색어 (공백으로 나눈 단어가 모두 제목이나 요약에 든 기사). null이면 검색하지 않음 */
  q?: string | null
  /** 이 라벨이 붙은 소스(꺼진 소스 포함)의 기사. null이면 전체 */
  label?: string | null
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
      cursor: query.cursor,
      size: query.size,
    },
    signal,
  )
}
