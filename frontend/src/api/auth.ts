import { getJson, sendJson } from './client'
import type { CurrentUserResponse, LoginRequest } from './types'

/**
 * GET /api/auth/me: 로그인했으면 사용자, 아니면 401(ApiError).
 * 401은 "아직 로그인 안 함"이라는 답이므로 로그인 화면으로 보내는 처리를 부르지 않는다 (부르는 쪽이 판단).
 * 응답과 함께 CSRF 쿠키가 없으면 내려온다 → 그 뒤의 로그인 요청에 쓸 토큰이 생긴다.
 */
export function fetchCurrentUser(signal?: AbortSignal): Promise<CurrentUserResponse> {
  return getJson<CurrentUserResponse>('/api/auth/me', {}, signal, { ignoreUnauthorized: true })
}

/**
 * POST /api/auth/login (204): 세션 쿠키와 새 CSRF 토큰을 받는다.
 * 400(빈 값, errors), 401(아이디 또는 비밀번호가 틀림), 429(시도 초과, retryAfterSeconds).
 * 여기의 401은 "비밀번호 틀림"이라 로그인 화면으로 보내는 처리를 부르지 않는다.
 */
export function login(request: LoginRequest): Promise<void> {
  return sendJson<void>('POST', '/api/auth/login', request, undefined, { ignoreUnauthorized: true })
}

/** POST /api/auth/logout (204): 세션을 끝낸다. 로그인 안 했어도 204 */
export function logout(): Promise<void> {
  return sendJson<void>('POST', '/api/auth/logout')
}
