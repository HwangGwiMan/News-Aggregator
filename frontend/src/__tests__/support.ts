// 테스트 공용 도우미. 파일 이름이 *.spec.ts가 아니라서 Vitest가 테스트로 실행하지는 않는다.
import { vi } from 'vitest'
import type { ItemPageResponse, ItemResponse, SourceResponse } from '@/api/types'

export function jsonResponse(
  body: unknown,
  status = 200,
  contentType = 'application/json',
): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': contentType } })
}

export function problemResponse(status: number, detail: string, extra: object = {}): Response {
  return jsonResponse(
    { type: 'about:blank', title: 'Error', status, detail, ...extra },
    status,
    'application/problem+json',
  )
}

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
    ...overrides,
  }
}

export function page(ids: number[], nextCursor: string | null = null): ItemPageResponse {
  return { items: ids.map((id) => item(id)), nextCursor }
}

export function source(id: number, name: string, enabled = true): SourceResponse {
  return {
    id,
    name,
    type: 'RSS',
    url: `https://source${id}.example.com/rss`,
    enabled,
    fetchIntervalMinutes: 30,
    nextFetchAt: '2026-12-04T02:00:00Z',
    lastFetchedAt: null,
    consecutiveFailures: 0,
    lastError: null,
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
  }
}

export interface PendingRequest {
  url: string
  signal: AbortSignal | undefined
  respond: (response: Response) => void
  fail: (error: unknown) => void
}

/**
 * 응답 시점을 테스트가 정하는 가짜 fetch. 요청은 requests에 쌓이고, 테스트가 respond/fail을 부를 때 끝난다.
 * 실제 fetch처럼 취소(abort)되면 AbortError로 끝난다. ignoreAbort면 취소돼도 끝나지 않는다(늦게 온 응답 흉내).
 */
export function controllableFetch(options: { ignoreAbort?: boolean } = {}) {
  const requests: PendingRequest[] = []
  const fetch = vi.fn<typeof globalThis.fetch>((input, init) => {
    return new Promise<Response>((resolve, reject) => {
      const signal = init?.signal ?? undefined
      requests.push({ url: String(input), signal, respond: resolve, fail: reject })
      if (!options.ignoreAbort) {
        signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')))
      }
    })
  })
  return { fetch, requests }
}

/** 요청 URL의 쿼리 파라미터 */
export function queryOf(url: string): Record<string, string> {
  return Object.fromEntries(new URL(url, 'http://localhost').searchParams)
}
