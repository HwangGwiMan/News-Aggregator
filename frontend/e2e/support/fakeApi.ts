import type { Page, Route } from '@playwright/test'
import type {
  ItemPageResponse,
  ItemResponse,
  LabelResponse,
  SourceCreateRequest,
  SourceResponse,
  SourceUpdateRequest,
} from '../../src/api/types'
import { source } from './data'

/**
 * 브라우저의 /api 요청에 답하는 가짜 백엔드. 테스트마다 새로 만들고(fixtures.ts), 상태는 메모리에만 있다.
 *
 * 실제 백엔드의 계약(루트 CLAUDE.md "API 규칙", "API 인증")을 화면에 필요한 만큼만 흉내 낸다:
 * - 로그인 안 했으면 로그인·로그아웃·`me` 말고 모든 API가 401 ProblemDetail
 * - CSRF: 쿠키 `XSRF-TOKEN`이 없으면 응답에 새로 내려 주고, 바꾸는 요청은 쿠키와 헤더 `X-XSRF-TOKEN`이 같아야 한다(아니면 403)
 * - 로그인·로그아웃하면 토큰을 새로 내려 준다
 * - 소스 등록·수정: 같은 URL이면 409, 없는 소스는 404. 라벨은 이름순으로 돌려준다
 * - 즐겨찾기 PUT·DELETE: 204(멱등), 없는 기사는 404. 기사 목록 `bookmarked=true`면 즐겨찾기한 기사만
 * 흉내 내지 않는 것: 검색의 형태소·정렬 규칙, 입력 검증(400) 등 서버의 판단. 기사는 넣은 순서(최신순으로 넣는다)대로 돌려준다.
 * 400·422·502 같은 응답, 서버가 판단하는 응답(미리보기·피드 찾기·OPML 가져오기·내보내기)은 테스트가 on()으로 정한다.
 * 실제 백엔드와 어긋날 수 있으므로 화면 테스트에 필요한 것만 둔다. 서버 규칙 자체는 백엔드 테스트의 몫이다.
 */
export class FakeApi {
  /** 로그인한 아이디. null이면 로그인 안 함. 테스트는 기본으로 로그인한 상태에서 시작한다 */
  user: string | null = 'tester'
  /** 로그인에 쓰는 계정. 아이디는 대소문자를 구분하지 않는다(서버와 같음) */
  readonly account = { username: 'tester', password: 'test-password' }
  sources: SourceResponse[] = []
  /** 최신순으로 넣는다 (서버의 정렬을 흉내 내지 않는다) */
  items: ItemResponse[] = []
  /** 받은 요청 (순서대로). 화면이 무엇을 보냈는지 확인할 때 쓴다 */
  readonly requests: ApiRequest[] = []

  private tokenSeq = 0
  private readonly overrides: Override[] = []

  /** 이 페이지의 /api 요청을 가짜로 받는다. 경로가 /api/로 시작하는 요청만 고른다(Vite 모듈 /src/api/…는 아님) */
  async install(page: Page): Promise<void> {
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      (route) => this.handle(route),
    )
  }

  /**
   * 특정 요청의 응답을 테스트가 정한다 (오류, 느린 응답 등). 나중에 등록한 것이 먼저.
   * handler가 undefined를 돌려주면 기본 처리로 넘어간다.
   */
  on(method: string, path: string, handler: OverrideHandler): void {
    this.overrides.unshift({ method, path, handler })
  }

  /** 경로가 같은 요청들 (쿼리는 보지 않는다) */
  requestsTo(method: string, path: string): ApiRequest[] {
    return this.requests.filter((r) => r.method === method && r.path === path)
  }

  private async handle(route: Route): Promise<void> {
    const request = route.request()
    const url = new URL(request.url())
    const headers = await request.allHeaders()
    const cookieToken = readCookie(headers.cookie, 'XSRF-TOKEN')
    const call: ApiRequest = {
      method: request.method(),
      path: url.pathname,
      query: url.searchParams,
      body: parseBody(request.postData()),
      rawBody: request.postDataBuffer(),
      csrfHeader: headers['x-xsrf-token'] ?? null,
    }
    this.requests.push(call)

    let response: FakeResponse | undefined
    for (const o of this.overrides) {
      if (o.method === call.method && o.path === call.path) {
        response = await o.handler(call)
        if (response) break
      }
    }
    response ??= this.respond(call, cookieToken)

    const responseHeaders: Record<string, string> = { ...response.headers }
    // 쿠키가 없거나 로그인·로그아웃으로 토큰이 바뀌면 새 토큰을 내려 준다 (Spring의 쿠키 CSRF 저장소와 같게)
    if (!cookieToken || response.rotateCsrf) {
      responseHeaders['set-cookie'] = `XSRF-TOKEN=token-${++this.tokenSeq}; Path=/; SameSite=Lax`
    }
    if (response.file) {
      await route.fulfill({
        status: response.status,
        headers: responseHeaders,
        contentType: response.file.contentType,
        body: response.file.body,
      })
    } else if (response.body === undefined) {
      await route.fulfill({ status: response.status, headers: responseHeaders })
    } else {
      await route.fulfill({
        status: response.status,
        headers: responseHeaders,
        contentType: response.status >= 400 ? 'application/problem+json' : 'application/json',
        body: JSON.stringify(response.body),
      })
    }
  }

  private respond(call: ApiRequest, cookieToken: string | null): FakeResponse {
    const changes = !['GET', 'HEAD'].includes(call.method)
    // 서버는 로그인보다 CSRF를 먼저 확인한다 (로그인 안 했어도 토큰이 틀리면 403)
    if (changes && (!cookieToken || call.csrfHeader !== cookieToken)) {
      return problem(403, 'CSRF 토큰이 없거나 맞지 않습니다.')
    }
    const key = `${call.method} ${call.path}`
    if (key === 'POST /api/auth/login') return this.login(call.body)
    if (key === 'POST /api/auth/logout') {
      this.user = null
      return { status: 204, rotateCsrf: true }
    }
    if (key === 'GET /api/auth/me') {
      return this.user
        ? { status: 200, body: { username: this.user } }
        : problem(401, '로그인이 필요합니다')
    }
    if (!this.user) return problem(401, '로그인이 필요합니다')

    if (key === 'GET /api/items') return { status: 200, body: this.itemPage(call.query) }
    if (key === 'GET /api/sources') return { status: 200, body: this.sources }
    if (key === 'GET /api/labels') return { status: 200, body: this.labels() }
    if (key === 'POST /api/sources') return this.createSource(call.body as SourceCreateRequest)
    const sourcePath = /^\/api\/sources\/(\d+)$/u.exec(call.path)
    if (sourcePath) {
      const found = this.sources.find((s) => s.id === Number(sourcePath[1]))
      if (!found) return problem(404, `소스를 찾을 수 없습니다: ${sourcePath[1]}`)
      if (call.method === 'GET') return { status: 200, body: found }
      if (call.method === 'PATCH') return this.updateSource(found, call.body as SourceUpdateRequest)
    }
    const bookmarkPath = /^\/api\/items\/(\d+)\/bookmark$/u.exec(call.path)
    if (bookmarkPath && (call.method === 'PUT' || call.method === 'DELETE')) {
      const found = this.items.find((i) => i.id === Number(bookmarkPath[1]))
      if (!found) return problem(404, `기사를 찾을 수 없습니다: ${bookmarkPath[1]}`)
      found.bookmarked = call.method === 'PUT'
      return { status: 204 }
    }
    return problem(404, `가짜 API에 없는 요청: ${key}`)
  }

  private login(body: unknown): FakeResponse {
    const { username, password } = (body ?? {}) as { username?: string; password?: string }
    const errors = [
      ...(username ? [] : [{ field: 'username', message: '아이디를 입력해 주세요' }]),
      ...(password ? [] : [{ field: 'password', message: '비밀번호를 입력해 주세요' }]),
    ]
    if (errors.length > 0) return problem(400, '입력값이 올바르지 않습니다', { errors })
    if (
      username!.toLowerCase() !== this.account.username.toLowerCase() ||
      password !== this.account.password
    ) {
      return problem(401, '아이디 또는 비밀번호가 맞지 않습니다')
    }
    this.user = this.account.username
    return { status: 204, rotateCsrf: true }
  }

  private createSource(body: SourceCreateRequest): FakeResponse {
    if (this.sources.some((s) => s.url === body.url)) {
      return problem(409, `이미 등록된 URL: ${body.url}`)
    }
    const created = source(Math.max(0, ...this.sources.map((s) => s.id)) + 1, body.name, {
      type: body.type,
      url: body.url,
      fetchIntervalMinutes: body.fetchIntervalMinutes ?? 30,
      html: body.html ?? null,
      labels: sortedLabels(body.labels ?? []),
      lastFetchedAt: null,
    })
    this.sources.push(created)
    return { status: 201, body: created, headers: { location: `/api/sources/${created.id}` } }
  }

  private updateSource(target: SourceResponse, patch: SourceUpdateRequest): FakeResponse {
    if (patch.url !== undefined && this.sources.some((s) => s !== target && s.url === patch.url)) {
      return problem(409, `이미 등록된 URL: ${patch.url}`)
    }
    const { labels, ...rest } = patch
    Object.assign(target, rest, labels === undefined ? {} : { labels: sortedLabels(labels) })
    return { status: 200, body: target }
  }

  /** 조건(소스, 라벨, 검색어, 즐겨찾기만)으로 거르고 넣은 순서대로 나눈다. 커서는 다음 시작 위치(화면은 열어 보지 않는다) */
  private itemPage(query: URLSearchParams): ItemPageResponse {
    const sourceId = query.get('sourceId')
    const label = query.get('label')
    const bookmarkedOnly = query.get('bookmarked') === 'true'
    const words = (query.get('q') ?? '').toLowerCase().split(/\s+/u).filter(Boolean)
    const labelled = new Set(
      this.sources.filter((s) => label && s.labels.includes(label)).map((s) => s.id),
    )
    const matched = this.items
      .filter((i) => !sourceId || String(i.source.id) === sourceId)
      .filter((i) => !label || labelled.has(i.source.id))
      .filter((i) => !bookmarkedOnly || i.bookmarked)
      .filter((i) => {
        const text = `${i.title} ${i.summary ?? ''}`.toLowerCase()
        return words.every((word) => text.includes(word))
      })
    const start = Number(query.get('cursor') ?? 0)
    const size = Number(query.get('size') ?? 20)
    const end = start + size
    return {
      items: matched.slice(start, end),
      nextCursor: end < matched.length ? String(end) : null,
    }
  }

  private labels(): LabelResponse[] {
    const counts = new Map<string, number>()
    for (const label of this.sources.flatMap((s) => s.labels)) {
      counts.set(label, (counts.get(label) ?? 0) + 1)
    }
    return [...counts]
      .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
      .map(([name, sourceCount]) => ({ name, sourceCount }))
  }
}

export interface ApiRequest {
  method: string
  /** 쿼리를 뺀 경로 */
  path: string
  query: URLSearchParams
  /** JSON 본문(파싱한 값). JSON이 아니면 글자 그대로, 없으면 undefined */
  body: unknown
  /** 보낸 본문의 바이트 그대로 (파일 업로드: 인코딩을 바꾸지 않고 보냈는지 확인). 없으면 null */
  rawBody: Buffer | null
  /** 보낸 X-XSRF-TOKEN 헤더 */
  csrfHeader: string | null
}

export interface FakeResponse {
  status: number
  /** undefined면 본문 없음. 400 이상이면 ProblemDetail로 보낸다 */
  body?: unknown
  headers?: Record<string, string>
  /** 새 CSRF 토큰 쿠키를 내려 준다 (로그인·로그아웃) */
  rotateCsrf?: boolean
  /** JSON이 아닌 본문 (OPML 내보내기 파일). 있으면 body 대신 보낸다 */
  file?: { contentType: string; body: string | Buffer }
}

type OverrideHandler = (
  request: ApiRequest,
) => FakeResponse | undefined | Promise<FakeResponse | undefined>

interface Override {
  method: string
  path: string
  handler: OverrideHandler
}

/** ProblemDetail 응답 (서버의 ApiExceptionHandler와 같은 모양) */
export function problem(status: number, detail: string, extra: object = {}): FakeResponse {
  return { status, body: { type: 'about:blank', title: 'Error', status, detail, ...extra } }
}

/** 서버처럼 같은 이름을 하나로 치고 이름순으로 (정리 규칙은 흉내 내지 않는다) */
function sortedLabels(labels: readonly string[]): string[] {
  return [...new Set(labels)].sort((a, b) => (a < b ? -1 : a > b ? 1 : 0))
}

function readCookie(header: string | undefined, name: string): string | null {
  for (const part of (header ?? '').split(';')) {
    const [key, ...value] = part.trim().split('=')
    if (key === name) return decodeURIComponent(value.join('='))
  }
  return null
}

function parseBody(data: string | null): unknown {
  if (!data) return undefined
  try {
    return JSON.parse(data)
  } catch {
    return data
  }
}
