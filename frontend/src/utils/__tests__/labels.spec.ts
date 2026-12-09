import { describe, expect, it } from 'vitest'
import { caseVariantOf, labelError, normalizeLabel, normalizeLabels, sameLabels } from '../labels'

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
