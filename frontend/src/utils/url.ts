/**
 * 링크로 써도 안전한 주소면 그대로, 아니면 null.
 *
 * Vue는 :href 값을 걸러 주지 않는다. "javascript:..." 주소가 링크가 되면 누르는 순간 스크립트가 실행된다.
 * 서버는 http/https 기사만 저장하지만, 외부에서 온 값이라 화면에서도 한 번 더 막는다.
 */
export function safeHttpUrl(url: string): string | null {
  try {
    const { protocol } = new URL(url)
    return protocol === 'http:' || protocol === 'https:' ? url : null
  } catch {
    return null
  }
}
