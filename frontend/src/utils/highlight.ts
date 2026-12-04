/** 글자 조각. match면 검색 단어와 맞은 부분 */
export interface TextPart {
  text: string
  match: boolean
}

const escapeRegExp = (text: string) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')

/**
 * 글을 검색 단어와 맞은 조각/아닌 조각으로 나눈다. 화면은 조각마다 `{{ }}`로 출력하고 맞은 조각만 `<mark>`로 감싼다.
 * HTML 문자열을 만들어 `v-html`로 넣지 않으므로 기사 글에 `<script>`가 있어도 글자로만 보인다.
 *
 * - 대소문자는 무시한다 (서버 검색이 `ilike`라서 "Vue"로 "vue"도 찾는다)
 * - 단어끼리 겹치면 긴 단어를 먼저 본다 ("경제"와 "경제정책"이면 "경제정책" 전체를 표시)
 */
export function highlightParts(text: string, words: readonly string[]): TextPart[] {
  const needles = [...new Set(words.filter((word) => word !== ''))].sort(
    (a, b) => b.length - a.length,
  )
  if (needles.length === 0 || text === '') return text === '' ? [] : [{ text, match: false }]

  // 괄호(캡처)로 감싸 split하면 맞은 부분도 결과에 남는다: 짝수 칸 = 맞지 않은 글, 홀수 칸 = 맞은 글.
  const pattern = new RegExp(`(${needles.map(escapeRegExp).join('|')})`, 'iu')
  return text
    .split(pattern)
    .map((part, index) => ({ text: part, match: index % 2 === 1 }))
    .filter((part) => part.text !== '')
}
