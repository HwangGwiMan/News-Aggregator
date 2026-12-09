import { describe, expect, it } from 'vitest'
import { normalizeSearchQuery, queryText, searchQueryError, searchWords } from '../searchQuery'

describe('searchWords', () => {
  it('유니코드 공백으로 나누고 빈 단어와 같은 단어를 뺀다', () => {
    expect(searchWords('  경제 금리　경제\t물가 ')).toEqual(['경제', '금리', '물가'])
    expect(searchWords(' 　 ')).toEqual([])
  })
})

describe('normalizeSearchQuery', () => {
  it('단어를 공백 하나로 잇고, 공백뿐이면 null', () => {
    expect(normalizeSearchQuery(' 경제   금리 ')).toBe('경제 금리')
    expect(normalizeSearchQuery('   ')).toBeNull()
    expect(normalizeSearchQuery('')).toBeNull()
  })
})

describe('searchQueryError', () => {
  it('제어 문자(NUL 등)가 든 단어는 거절하고, 탭·줄 바꿈은 단어 구분자로 받는다', () => {
    expect(searchQueryError('경제\u0000')).toBe(
      '검색어에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다.',
    )
    expect(searchQueryError('a\u0007 b')).not.toBeNull()
    expect(searchQueryError('경제\t금리\n물가')).toBeNull()
  })

  it('5단어까지는 괜찮고 6단어부터 거절한다 (같은 단어는 한 번으로 센다)', () => {
    expect(searchQueryError('a b c d e')).toBeNull()
    expect(searchQueryError('a b c d e a')).toBeNull()
    expect(searchQueryError('a b c d e f')).toBe(
      '검색어는 5단어까지 넣을 수 있습니다. (지금 6단어)',
    )
  })

  it('공백을 하나로 줄인 뒤 100자까지. 이모지도 한 글자로 센다', () => {
    expect(searchQueryError('가'.repeat(100))).toBeNull()
    expect(searchQueryError(`${'가'.repeat(50)}     ${'나'.repeat(49)}`)).toBeNull()
    expect(searchQueryError('😀'.repeat(100))).toBeNull()
    expect(searchQueryError('가'.repeat(101))).toBe(
      '검색어는 100자까지 넣을 수 있습니다. (지금 101자)',
    )
  })

  it('빈 검색어는 오류가 아니다 (검색하지 않음)', () => {
    expect(searchQueryError('  ')).toBeNull()
  })
})

describe('queryText', () => {
  it('첫 번째 문자열 값, 없으면 빈 문자열', () => {
    expect(queryText('경제')).toBe('경제')
    expect(queryText(['경제', '금리'])).toBe('경제')
    expect(queryText(undefined)).toBe('')
    expect(queryText(null)).toBe('')
  })
})
