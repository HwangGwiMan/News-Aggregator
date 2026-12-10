import { describe, expect, it } from 'vitest'
import {
  caseVariantOf,
  emptyItemsMessage,
  labelError,
  normalizeLabel,
  normalizeLabels,
  readLabelQuery,
  sameLabels,
} from '../labels'

describe('normalizeLabel', () => {
  it('유니코드 공백(전각·줄 바꿈 없는 공백·탭·줄 바꿈)을 하나로 줄이고 앞뒤를 지운다', () => {
    expect(normalizeLabel('  경제　 뉴스\t\n')).toBe('경제 뉴스')
    expect(normalizeLabel('   ')).toBe('')
  })

  it('유니코드 공백이 아닌 글자(U+FEFF)는 지우지 않는다 (서버와 같게)', () => {
    expect(normalizeLabel('﻿AI')).toBe('﻿AI')
  })
})

describe('labelError', () => {
  it('빈 라벨', () => {
    expect(labelError('')).toBe('빈 라벨은 쓸 수 없습니다.')
  })

  it('제어 문자', () => {
    expect(labelError('AI\u0000')).toBe('라벨에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다.')
  })

  it('30자까지. 길이는 코드 포인트로 센다 (이모지 하나 = 1자)', () => {
    expect(labelError('가'.repeat(30))).toBeNull()
    expect(labelError('😀'.repeat(30))).toBeNull()
    expect(labelError('가'.repeat(31))).toBe('라벨은 30자까지 쓸 수 있습니다. (지금 31자)')
  })
})

describe('normalizeLabels', () => {
  it('정리한 뒤 같은 이름을 하나로, 처음 나온 순서대로', () => {
    expect(normalizeLabels(['경제', ' AI ', '경제 ', 'ai'])).toEqual(['경제', 'AI', 'ai'])
  })
})

describe('sameLabels', () => {
  it('순서와 공백은 보지 않는다', () => {
    expect(sameLabels(['AI', '경제'], ['경제 ', 'AI'])).toBe(true)
  })

  it('하나라도 다르거나 대소문자가 다르면 다르다', () => {
    expect(sameLabels(['AI'], ['AI', '경제'])).toBe(false)
    expect(sameLabels(['AI'], ['ai'])).toBe(false)
    expect(sameLabels([], [])).toBe(true)
  })
})

describe('caseVariantOf', () => {
  it('대소문자만 다른 기존 라벨을 찾는다', () => {
    expect(caseVariantOf('ai', ['경제', 'AI'])).toBe('AI')
  })

  it('똑같은 이름이거나 없으면 null', () => {
    expect(caseVariantOf('AI', ['AI'])).toBeNull()
    expect(caseVariantOf('ML', ['AI'])).toBeNull()
  })
})

describe('readLabelQuery', () => {
  it('서버와 같이 정리한 라벨을 읽는다', () => {
    expect(readLabelQuery('  AI　 뉴스 ')).toEqual({ label: 'AI 뉴스', error: null })
  })

  it('비었거나 공백뿐이면 조건 없음 (오류 아님)', () => {
    expect(readLabelQuery('')).toEqual({ label: null, error: null })
    expect(readLabelQuery(' \t ')).toEqual({ label: null, error: null })
  })

  it('서버가 400으로 거절할 값이면 오류 (31자 이상, 제어 문자)', () => {
    expect(readLabelQuery('가'.repeat(30))).toEqual({ label: '가'.repeat(30), error: null })
    expect(readLabelQuery('가'.repeat(31))).toEqual({
      label: null,
      error: '라벨은 30자까지 쓸 수 있습니다. (지금 31자)',
    })
    expect(readLabelQuery('A\u0000I').error).toBe(
      '라벨에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다.',
    )
  })
})

describe('emptyItemsMessage', () => {
  it('즐겨찾기만 보는 중이면 그것도 알린다', () => {
    expect(
      emptyItemsMessage({ search: null, label: null, sourceSelected: false, bookmarked: true }),
    ).toBe('즐겨찾기한 기사가 없습니다.')
    expect(
      emptyItemsMessage({ search: null, label: 'AI', sourceSelected: true, bookmarked: true }),
    ).toBe("'AI' 라벨·선택한 소스에 즐겨찾기한 기사가 없습니다.")
    expect(
      emptyItemsMessage({ search: '경제', label: null, sourceSelected: true, bookmarked: true }),
    ).toBe("즐겨찾기한 기사 중 선택한 소스에서 '경제'에 맞는 기사가 없습니다.")
  })

  it('조건이 없거나 소스만 골랐으면 기본 문구(undefined)', () => {
    expect(emptyItemsMessage({ search: null, label: null, sourceSelected: false })).toBeUndefined()
    expect(emptyItemsMessage({ search: null, label: null, sourceSelected: true })).toBeUndefined()
  })

  it('검색어가 있으면 고른 조건을 앞에 붙인다', () => {
    expect(emptyItemsMessage({ search: '경제', label: null, sourceSelected: false })).toBe(
      "'경제'에 맞는 기사가 없습니다.",
    )
    expect(emptyItemsMessage({ search: '경제', label: null, sourceSelected: true })).toBe(
      "선택한 소스에서 '경제'에 맞는 기사가 없습니다.",
    )
    expect(emptyItemsMessage({ search: '경제', label: 'AI', sourceSelected: true })).toBe(
      "'AI' 라벨·선택한 소스에서 '경제'에 맞는 기사가 없습니다.",
    )
  })

  it('라벨만 골랐으면 라벨을 넣어 알린다', () => {
    expect(emptyItemsMessage({ search: null, label: 'AI', sourceSelected: false })).toBe(
      "'AI' 라벨이 붙은 소스의 기사가 없습니다.",
    )
    expect(emptyItemsMessage({ search: null, label: 'AI', sourceSelected: true })).toBe(
      "선택한 소스에서 'AI' 라벨로 찾은 기사가 없습니다.",
    )
  })
})
