import type { FieldViolation, ProblemDetail } from './types'

/** 서버가 2xx가 아닌 응답을 보냈을 때. 본문이 ProblemDetail이면 그 내용을 담는다. */
export class ApiError extends Error {
  readonly status: number
  readonly problem: ProblemDetail | null
  /** 429 등에서 서버가 Retry-After(초)로 알려 준 기다릴 시간. 없으면 null */
  readonly retryAfterSeconds: number | null

  constructor(
    status: number,
    problem: ProblemDetail | null,
    retryAfterSeconds: number | null = null,
  ) {
    super(problem?.detail ?? problem?.title ?? fallbackMessage(status))
    this.name = 'ApiError'
    this.status = status
    this.problem = problem
    this.retryAfterSeconds = retryAfterSeconds
  }

  /** 검증 실패면 틀린 필드 목록, 아니면 빈 배열 */
  get errors(): FieldViolation[] {
    return this.problem?.errors ?? []
  }
}

/**
 * 본문이 ProblemDetail이 아닐 때의 문구.
 * 502/503/504는 앞단 프록시(개발 중에는 Vite)가 백엔드에 닿지 못했다는 뜻이라 "연결할 수 없음"으로 안내한다.
 */
function fallbackMessage(status: number): string {
  if (status === 502 || status === 503 || status === 504) {
    return `서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요. (HTTP ${status})`
  }
  return `서버 오류가 발생했습니다. (HTTP ${status})`
}

/** 응답을 받지 못했을 때 (서버 꺼짐, 네트워크 끊김 등). */
export class NetworkError extends Error {
  /** 원인이 된 오류 (fetch가 던진 TypeError 등). 디버깅용 */
  readonly cause: unknown

  constructor(cause: unknown) {
    super('서버에 연결할 수 없습니다.')
    this.name = 'NetworkError'
    this.cause = cause
  }
}

/** AbortController로 취소한 요청인지. 취소는 오류가 아니므로 화면에 보여 주지 않는다. */
export function isAbortError(error: unknown): boolean {
  // instanceof DOMException 대신 이름으로 본다. 실행 환경(브라우저, Node, jsdom)마다 DOMException 클래스가 다를 수 있다.
  return (
    typeof error === 'object' &&
    error !== null &&
    (error as { name?: unknown }).name === 'AbortError'
  )
}

/** 화면에 보여 줄 오류 문구. 예상하지 못한 오류는 내부 메시지를 그대로 보여 주지 않는다. */
export function describeError(error: unknown): string {
  if (error instanceof ApiError) {
    // 검증 실패면 detail은 "입력값이 올바르지 않습니다"뿐이므로, 어느 값이 왜 틀렸는지 덧붙인다.
    const fields = error.errors.map((e) => `${e.field}: ${e.message}`)
    return fields.length > 0 ? `${error.message} (${fields.join(', ')})` : error.message
  }
  if (error instanceof NetworkError) {
    return error.message
  }
  return '알 수 없는 오류가 발생했습니다.'
}

type QueryValue = string | number | null | undefined

/** 요청마다 달리할 수 있는 처리 */
export interface RequestOptions {
  /**
   * true면 401이어도 "로그인이 필요함" 처리(setUnauthorizedHandler)를 부르지 않는다.
   * 401이 다른 뜻인 요청에 쓴다: 로그인(비밀번호 틀림), 로그인 확인(아직 로그인 안 함 — 부르는 쪽이 처리).
   */
  ignoreUnauthorized?: boolean
}

let unauthorizedHandler: (() => void) | null = null

/**
 * API가 401(로그인 필요)을 주면 부를 함수를 등록한다. 라우터가 "로그인 화면으로 보내기"를 등록한다.
 * client가 라우터를 직접 알지 않게 하려고 함수를 받는다 (테스트에서도 라우터 없이 확인할 수 있다).
 * 함수를 부른 뒤에도 요청은 ApiError(401)로 끝난다.
 */
export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler
}

/** 서버(Spring Security)가 CSRF 토큰을 내려 주는 쿠키와, 바꾸는 요청에 토큰을 실어 보낼 헤더 */
export const CSRF_COOKIE = 'XSRF-TOKEN'
export const CSRF_HEADER = 'X-XSRF-TOKEN'

/**
 * CSRF 토큰을 쿠키에서 읽는다. 없으면 null.
 * 로그인·로그아웃하면 서버가 토큰을 바꾸므로 값을 저장해 두지 않고 요청마다 읽는다.
 */
export function readCsrfToken(): string | null {
  for (const part of document.cookie.split(';')) {
    const separator = part.indexOf('=')
    if (separator < 0 || part.slice(0, separator).trim() !== CSRF_COOKIE) continue
    const raw = part.slice(separator + 1).trim()
    try {
      return decodeURIComponent(raw)
    } catch {
      return raw
    }
  }
  return null
}

/** Accept 헤더. 오류 응답(application/problem+json)도 받겠다고 알린다. */
const ACCEPT = 'application/json, application/problem+json'

/**
 * GET 요청을 보내고 JSON 본문을 돌려준다.
 *
 * - query에서 null/undefined/빈 문자열인 값은 보내지 않는다 (서버에서 "없음"과 같은 뜻)
 * - 2xx가 아니면 ApiError, 응답 자체를 못 받으면 NetworkError. 취소(abort)는 그대로 던진다
 */
export function getJson<T>(
  path: string,
  query: Record<string, QueryValue> = {},
  signal?: AbortSignal,
  options: RequestOptions = {},
): Promise<T> {
  const params = new URLSearchParams()
  for (const [name, value] of Object.entries(query)) {
    if (value !== null && value !== undefined && value !== '') {
      params.set(name, String(value))
    }
  }
  const queryString = params.toString()
  const url = queryString ? `${path}?${queryString}` : path
  return request<T>(url, { headers: { Accept: ACCEPT }, signal }, options)
}

/**
 * 상태를 바꾸는 요청(POST, PATCH 등). body가 있으면 JSON으로 보내고, 응답 JSON 본문을 돌려준다.
 * 응답이 204(본문 없음)면 undefined. 오류 처리는 getJson과 같다.
 *
 * CSRF 토큰(쿠키)을 헤더로 함께 보낸다. 서버는 바꾸는 요청에 이 헤더가 없거나 틀리면 403으로 거절한다.
 * 다른 사이트의 페이지는 우리 쿠키를 읽을 수 없으므로 이 헤더를 만들 수 없다.
 */
export function sendJson<T>(
  method: 'POST' | 'PATCH' | 'PUT' | 'DELETE',
  path: string,
  body?: unknown,
  signal?: AbortSignal,
  options: RequestOptions = {},
): Promise<T> {
  // 본문이 없는 요청(fetch-now 등)에 Content-Type을 붙이지 않는다. 보낼 것이 없는데 형식을 알릴 이유가 없다.
  return body === undefined
    ? sendWithCsrf<T>(method, path, {}, undefined, signal, options)
    : sendWithCsrf<T>(
        method,
        path,
        { 'Content-Type': 'application/json' },
        JSON.stringify(body),
        signal,
        options,
      )
}

/**
 * 파일(Blob)을 **바이트 그대로** 본문으로 보내는 요청 (OPML 가져오기). 응답은 JSON. CSRF·오류 처리는 sendJson과 같다.
 * 문자열로 읽어 보내지 않는다: 인코딩(EUC-KR 등)은 서버가 파일의 XML 선언을 보고 판단한다.
 * Content-Type은 직접 붙이지 않는다(fetch가 파일의 type을 쓰고, 없으면 붙이지 않음. 서버는 보지 않는다).
 */
export function sendBlob<T>(
  method: 'POST' | 'PUT',
  path: string,
  body: Blob,
  signal?: AbortSignal,
): Promise<T> {
  return sendWithCsrf<T>(method, path, {}, body, signal, {})
}

/** 바꾸는 요청의 공통: CSRF 헤더를 붙이고, 토큰이 바뀐 403이면 한 번 다시 보낸다 */
async function sendWithCsrf<T>(
  method: string,
  path: string,
  extraHeaders: Record<string, string>,
  body: BodyInit | undefined,
  signal: AbortSignal | undefined,
  options: RequestOptions,
): Promise<T> {
  const headers: Record<string, string> = { Accept: ACCEPT, ...extraHeaders }
  const send = (csrfToken: string | null) =>
    request<T>(
      path,
      {
        method,
        // 토큰이 없으면 헤더 없이 보낸다(서버가 403)
        headers: csrfToken === null ? headers : { ...headers, [CSRF_HEADER]: csrfToken },
        body,
        signal,
      },
      options,
    )

  const sentToken = readCsrfToken()
  try {
    return await send(sentToken)
  } catch (error) {
    // 쿠키가 없거나 낡은 토큰이라 403이면, 서버가 그 403 응답에 새 토큰 쿠키를 실어 준다. 한 번만 다시 보낸다.
    // 예: 앱을 열 때 서버가 꺼져 있어 쿠키를 받지 못한 채 로그인. 서버는 CSRF를 먼저 확인하고 거절하므로
    // 처음 요청은 처리되지 않았다 (두 번 처리될 걱정 없음). 토큰이 그대로면 다른 이유의 403이라 다시 보내지 않는다.
    if (error instanceof ApiError && error.status === 403) {
      const freshToken = readCsrfToken()
      if (freshToken !== null && freshToken !== sentToken) {
        return send(freshToken)
      }
    }
    throw error
  }
}

/** 내려받은 파일: 본문과 응답 헤더(파일 이름은 Content-Disposition에 있다) */
export interface DownloadedFile {
  blob: Blob
  headers: Headers
}

/**
 * GET으로 파일을 받는다 (OPML 내보내기). 오류 처리는 getJson과 같다: 401이면 로그인 화면으로,
 * 오류 응답은 ApiError. 링크로 내려받으면 오류 응답(JSON)이 파일로 저장되고 화면은 모른다.
 */
export function getBlob(path: string, signal?: AbortSignal): Promise<DownloadedFile> {
  return request(path, { signal }, {}, async (response) => ({
    blob: await response.blob(),
    headers: response.headers,
  }))
}

/** API 호출은 모두 이 함수를 거친다: 네트워크 오류·취소·오류 응답을 한 곳에서 처리 */
async function request<T>(
  url: string,
  init: RequestInit,
  options: RequestOptions,
  read: (response: Response) => Promise<T> = (response) => response.json() as Promise<T>,
): Promise<T> {
  let response: Response
  try {
    response = await fetch(url, init)
  } catch (error) {
    if (isAbortError(error)) {
      throw error
    }
    throw new NetworkError(error)
  }

  if (!response.ok) {
    if (response.status === 401 && !options.ignoreUnauthorized) {
      unauthorizedHandler?.()
    }
    throw new ApiError(
      response.status,
      await readProblem(response),
      readRetryAfter(response.headers.get('Retry-After')),
    )
  }
  // 204(로그인·로그아웃 등)는 본문이 없어 json()이 실패한다
  if (response.status === 204) {
    return undefined as T
  }
  return read(response)
}

/**
 * Retry-After 헤더의 초. 서버는 초(정수)로 보낸다. 명세상 날짜 형식도 있지만 우리 서버는 쓰지 않으므로 null.
 */
export function readRetryAfter(value: string | null): number | null {
  if (value === null || !/^\d+$/.test(value.trim())) {
    return null
  }
  return Number(value.trim())
}

/** 오류 응답 본문이 JSON(ProblemDetail)이면 읽고, 아니면(프록시 오류 등) null. */
async function readProblem(response: Response): Promise<ProblemDetail | null> {
  const contentType = response.headers.get('Content-Type') ?? ''
  if (!contentType.includes('json')) {
    return null
  }
  try {
    return (await response.json()) as ProblemDetail
  } catch {
    return null
  }
}
