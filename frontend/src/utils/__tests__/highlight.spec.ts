import { describe, expect, it } from 'vitest'
import { highlightParts } from '../highlight'

const marked = (text: string, words: string[]) =>
  highlightParts(text, words)
    .map((p) => (p.match ? `[${p.text}]` : p.text))
    .join('')

describe('highlightParts', () => {
  it('맞은 부분을 조각으로 나눈다 (모든 곳, 원래 글자 그대로)', () => {
    expect(highlightParts('한국경제와 경제가', ['경제'])).toEqual([
      { text: '한국', match: false },
      { text: '경제', match: true },
      { text: '와 ', match: false },
      { text: '경제', match: true },
      { text: '가', match: false },
    ])
  })

  it('대소문자를 무시하고 원래 표기를 남긴다', () => {
    expect(marked('Vue와 VUE, vue', ['vue'])).toBe('[Vue]와 [VUE], [vue]')
  })

  it('여러 단어, 겹치면 긴 단어를 먼저', () => {
    expect(marked('경제정책과 금리', ['경제', '금리', '경제정책'])).toBe('[경제정책]과 [금리]')
  })

  it('정규식 특수 문자도 글자 그대로 찾는다', () => {
    expect(marked('C++ 1.5% (a.b)', ['c++', '1.5%', '(a.b)'])).toBe('[C++] [1.5%] [(a.b)]')
    expect(marked('abc', ['.'])).toBe('abc')
  })

  it('단어가 없거나 맞는 곳이 없으면 글 전체가 한 조각', () => {
    expect(highlightParts('기사', [])).toEqual([{ text: '기사', match: false }])
    expect(highlightParts('기사', ['경제'])).toEqual([{ text: '기사', match: false }])
    expect(highlightParts('', ['경제'])).toEqual([])
  })
})
