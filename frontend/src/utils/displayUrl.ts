import { decodePunycode } from '@/utils/punycode'

/**
 * 보여 줄 주소: 호스트의 punycode 라벨 가운데 **한글 라벨만** 한글로 바꾼다.
 * "https://xn--bj0bj06e.kr/rss" → "https://한글.kr/rss"
 *
 * 서버는 한글 도메인 소스 URL의 호스트를 punycode로 저장하고 응답한다(루트 CLAUDE.md "소스 관리").
 * 사용자가 입력한 적 없는 "xn--…"를 보여 주지 않으려고 글자만 바꾼다. 링크(href)와 서버에 보내는 값은 저장된 값을 쓴다.
 *
 * - 비슷한 글자 위장(IDN homograph, 예: 키릴 "аррӏе" = xn--80ak6aa92e)을 막으려고, 디코딩한 라벨이
 *   한글 음절과 영문 소문자·숫자·하이픈만으로 되어 있고 한글이 하나 이상일 때만 바꾼다. 아니면 "xn--…" 그대로.
 *   한글은 라틴 문자와 닮은 글자가 없어 이것만으로 위장에 쓰일 수 없다
 * - `new URL()`로 나누지 않는다: 호스트를 다시 punycode로 바꾸고 경로까지 정리해 버린다.
 *   서버(`Source.toAsciiHost`)처럼 "scheme://authority"를 정규식으로 떼어 호스트만 바꾸고 나머지는 글자 그대로 둔다
 */
export function toDisplayUrl(url: string): string {
  const match = SCHEME_AND_AUTHORITY.exec(url)
  if (!match) return url
  const [, scheme = '', authority = '', rest = ''] = match
  // authority = [userinfo@]host[:port]. 호스트만 바꾼다
  const at = authority.lastIndexOf('@')
  const userInfo = authority.slice(0, at + 1)
  const hostAndPort = authority.slice(at + 1)
  const port = PORT_SUFFIX.exec(hostAndPort)?.[0] ?? ''
  const host = hostAndPort.slice(0, hostAndPort.length - port.length)
  const displayHost = host.split('.').map(displayLabel).join('.')
  return scheme + userInfo + displayHost + port + rest
}

const SCHEME_AND_AUTHORITY = /^([^:/?#]+:\/\/)([^/?#]*)(.*)$/su
const PORT_SUFFIX = /:\d*$/u
const ACE_PREFIX = 'xn--'
/** 한글 음절(가~힣)과 도메인에 쓰는 ASCII(영문 소문자, 숫자, 하이픈)만. 한글이 하나는 있어야 한다 */
const HANGUL_LABEL = /^(?=.*[가-힣])[가-힣a-z0-9-]+$/u

function displayLabel(label: string): string {
  // 도메인은 대소문자를 구분하지 않는다. "XN--BJ0BJ06E"도 같은 라벨이라 소문자로 읽는다
  const lower = label.toLowerCase()
  if (!lower.startsWith(ACE_PREFIX)) return label
  const decoded = decodePunycode(lower.slice(ACE_PREFIX.length))
  return decoded !== null && HANGUL_LABEL.test(decoded) ? decoded : label
}
