import type { ItemResponse, SourceResponse } from '../../src/api/types'

// 가짜 API에 넣을 예시 데이터. 테스트는 바꿀 필드만 넘긴다.

export function source(
  id: number,
  name: string,
  overrides: Partial<SourceResponse> = {},
): SourceResponse {
  return {
    id,
    name,
    type: 'RSS',
    url: `https://source${id}.example.com/rss`,
    html: null,
    labels: [],
    enabled: true,
    fetchIntervalMinutes: 30,
    nextFetchAt: '2026-12-04T02:00:00Z',
    lastFetchedAt: '2026-12-04T01:30:00Z',
    consecutiveFailures: 0,
    lastError: null,
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
    ...overrides,
  }
}

/** 기사 하나. 원문 주소는 가짜 외부 사이트(news.example.com)다 */
export function item(id: number, overrides: Partial<ItemResponse> = {}): ItemResponse {
  return {
    id,
    title: `기사 ${id}`,
    url: `https://news.example.com/${id}`,
    summary: `요약 ${id}`,
    author: null,
    publishedAt: '2026-12-04T01:00:00Z',
    collectedAt: '2026-12-04T01:05:00Z',
    displayAt: '2026-12-04T01:00:00Z',
    source: { id: 1, name: '뉴스' },
    bookmarked: false,
    ...overrides,
  }
}

/** 최신순 기사 n개 (id가 큰 것이 먼저) */
export function items(count: number, overrides: Partial<ItemResponse> = {}): ItemResponse[] {
  return Array.from({ length: count }, (_, i) => item(count - i, overrides))
}
