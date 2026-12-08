/**
 * 로그인 뒤 돌아갈 주소(?redirect=)를 앱 안의 주소로만 받는다. 아니면 기사 목록('/').
 *
 * 주소창에서 누구나 바꿀 수 있는 값이라, 그대로 쓰면 "우리 로그인 화면 → 다른 사이트"로 보내는
 * 링크(열린 리다이렉트)를 만들 수 있다. 그래서 '/'로 시작하는 경로만 받는다.
 * - `//evil.com`: 브라우저는 다른 사이트 주소로 읽는다 (scheme만 생략한 주소)
 * - `/\evil.com`: 브라우저는 `\`를 `/`로 바꿔 읽는다
 * - 제어 문자(탭·줄 바꿈 등): 브라우저가 주소에서 지워 `/\t/evil.com`이 `//evil.com`이 된다
 * - 로그인 화면 자신: 돌아가 봐야 다시 로그인 화면이다
 */
export function safeRedirect(value: unknown): string {
  const raw = Array.isArray(value) ? value[0] : value
  if (typeof raw !== 'string' || !raw.startsWith('/') || raw.startsWith('//')) {
    return '/'
  }
  // \p{Cc}: 제어 문자 전체 (U+0000–001F, U+007F–009F)
  if (/[\p{Cc}\\]/u.test(raw)) {
    return '/'
  }
  if (/^\/login(?:[/?#]|$)/.test(raw)) {
    return '/'
  }
  return raw
}

/**
 * 로그인 화면으로 보낼 때의 쿼리. 돌아올 주소가 첫 화면('/')이면 붙이지 않는다 (주소를 짧게).
 */
export function loginQuery(fullPath: string): Record<string, string> {
  return fullPath === '/' ? {} : { redirect: fullPath }
}
