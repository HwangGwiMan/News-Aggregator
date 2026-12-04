import type { FieldViolation, ProblemDetail } from './types'

/** 서버가 2xx가 아닌 응답을 보냈을 때. 본문이 ProblemDetail이면 그 내용을 담는다. */
export class ApiError extends Error {
  readonly status: number
  readonly problem: ProblemDetail | null

  constructor(status: number, problem: ProblemDetail | null) {
    super(problem?.detail ?? problem?.title ?? fallbackMessage(status))
    this.name = 'ApiError'
    this.status = status
    this.problem = problem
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
): Promise<T> {
  const params = new URLSearchParams()
  for (const [name, value] of Object.entries(query)) {
    if (value !== null && value !== undefined && value !== '') {
      params.set(name, String(value))
    }
  }
  const queryString = params.toString()
  const url = queryString ? `${path}?${queryString}` : path
  return request<T>(url, { headers: { Accept: ACCEPT }, signal })
}

/**
 * 상태를 바꾸는 요청(POST, PATCH 등). body가 있으면 JSON으로 보내고, 응답 JSON 본문을 돌려준다.
 * 오류 처리는 getJson과 같다.
 */
export function sendJson<T>(
  method: 'POST' | 'PATCH' | 'PUT' | 'DELETE',
  path: string,
  body?: unknown,
  signal?: AbortSignal,
): Promise<T> {
  const headers: Record<string, string> = { Accept: ACCEPT }
  // 본문이 없는 요청(fetch-now 등)에 Content-Type을 붙이지 않는다. 보낼 것이 없는데 형식을 알릴 이유가 없다.
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  return request<T>(path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    signal,
  })
}

/** API 호출은 모두 이 함수를 거친다: 네트워크 오류·취소·오류 응답을 한 곳에서 처리 */
async function request<T>(url: string, init: RequestInit): Promise<T> {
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
    throw new ApiError(response.status, await readProblem(response))
  }
  return (await response.json()) as T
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
