// 테스트 공용 도우미. 파일 이름이 *.spec.ts가 아니라서 Vitest가 테스트로 실행하지는 않는다.
import { vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory } from 'vue-router'
import type { ItemPageResponse, ItemResponse, SourceResponse } from '@/api/types'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { resetAuth, setAuthenticated } from '@/composables/auth'

export function jsonResponse(
  body: unknown,
  status = 200,
  contentType = 'application/json',
): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': contentType } })
}

/** 본문 없는 성공 응답 (로그인·로그아웃의 204) */
export function noContentResponse(): Response {
  return new Response(null, { status: 204 })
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
    bookmarked: false,
    ...overrides,
  }
}

export function page(ids: number[], nextCursor: string | null = null): ItemPageResponse {
  return { items: ids.map((id) => item(id)), nextCursor }
}

export function source(
  id: number,
  name: string,
  enabled = true,
  overrides: Partial<SourceResponse> = {},
): SourceResponse {
  return {
    id,
    name,
    type: 'RSS',
    url: `https://source${id}.example.com/rss`,
    html: null,
    labels: [],
    enabled,
    fetchIntervalMinutes: 30,
    nextFetchAt: '2026-12-04T02:00:00Z',
    lastFetchedAt: null,
    consecutiveFailures: 0,
    lastError: null,
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
    ...overrides,
  }
}

export interface PendingRequest {
  url: string
  method: string
  /** 보낸 본문(JSON이면 파싱한 값). 없으면 undefined */
  body: unknown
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
      requests.push({
        url: String(input),
        method: init?.method ?? 'GET',
        body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined,
        signal,
        respond: resolve,
        fail: reject,
      })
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

/**
 * 경로별로 응답하는 가짜 서버. 기사 요청은 쿼리를 받아 응답을 정한다.
 * 라벨 목록은 labels가 없으면 빈 목록 (화면이 덤으로 부르는 요청이라)
 */
export function stubServer(handlers: {
  sources?: () => Response
  items?: (query: Record<string, string>) => Response
  labels?: () => Response
}) {
  const fetch = vi.fn<typeof globalThis.fetch>(async (input) => {
    const url = String(input)
    if (url === '/api/labels') return handlers.labels ? handlers.labels() : jsonResponse([])
    if (url.startsWith('/api/sources') && handlers.sources) return handlers.sources()
    if (url.startsWith('/api/items') && handlers.items) return handlers.items(queryOf(url))
    throw new Error(`예상하지 못한 요청: ${url}`)
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

export interface ApiCall {
  method: string
  /** 쿼리를 포함한 요청 주소 */
  path: string
  /** 보낸 JSON 본문(파싱한 값). 없으면 undefined */
  body: unknown
}

/**
 * 메서드·경로를 보고 응답하는 가짜 서버. 등록/수정처럼 같은 경로에 GET·POST·PATCH가 섞일 때 쓴다.
 * 받은 요청은 calls에 순서대로 쌓인다.
 *
 * 라벨 목록(GET /api/labels)은 화면이 덤으로 부르는 요청이라 기본으로 빈 목록을 준다(handler까지 가지 않음).
 * 라벨이 필요한 테스트는 options.labels로 응답을 정한다.
 */
export function stubApi(
  handler: (call: ApiCall) => Response | Promise<Response>,
  options: { labels?: () => Response } = {},
) {
  const calls: ApiCall[] = []
  const fetch = vi.fn<typeof globalThis.fetch>(async (input, init) => {
    const call: ApiCall = {
      method: init?.method ?? 'GET',
      path: String(input),
      body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined,
    }
    calls.push(call)
    if (call.method === 'GET' && call.path === '/api/labels') {
      return options.labels ? options.labels() : jsonResponse([])
    }
    return handler(call)
  })
  vi.stubGlobal('fetch', fetch)
  return calls
}

/** 기사 목록 요청들의 쿼리. 페이지 크기(size)는 화면마다 고정이라 빼고 비교한다 (소스 목록 요청도 뺀다) */
export function itemQueries(fetch: { mock: { calls: Parameters<typeof globalThis.fetch>[] } }) {
  return fetch.mock.calls
    .map(([input]) => String(input))
    .filter((url) => url.startsWith('/api/items'))
    .map((url) => {
      const query = queryOf(url)
      delete query.size
      return query
    })
}

/**
 * 라우터를 붙여 앱 전체를 띄운다. 브라우저 주소창 대신 메모리 history를 쓴다.
 * 첫 화면의 요청까지 끝난 상태로 돌려준다.
 *
 * 기본은 'tester'로 로그인한 상태에서 시작한다 (로그인 확인 요청 없이). 로그인 흐름을 볼 때는
 * loggedInAs: null로 "확인 전"에서 시작해, 가짜 서버가 GET /api/auth/me에 답하게 한다.
 */
export async function mountApp(
  path: string,
  options: { loggedInAs?: string | null; attachToDocument?: boolean } = {},
) {
  const { loggedInAs = 'tester', attachToDocument = false } = options
  if (loggedInAs === null) {
    resetAuth()
  } else {
    setAuthenticated(loggedInAs)
  }
  const router = createAppRouter(createMemoryHistory())
  await router.push(path)
  await router.isReady()
  // 포커스를 확인하려면 문서에 붙여야 한다 (테스트가 끝나면 unmount)
  const wrapper = mount(App, {
    global: { plugins: [router] },
    attachTo: attachToDocument ? document.body : undefined,
  })
  await flushPromises()
  return { wrapper, router }
}
