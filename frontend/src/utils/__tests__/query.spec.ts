import { describe, expect, it } from 'vitest'
import { parseFlag, parsePositiveInt } from '../query'

describe('parsePositiveInt', () => {
  it('양의 정수 문자열은 숫자로 읽는다', () => {
    expect(parsePositiveInt('1')).toBe(1)
    expect(parsePositiveInt('42')).toBe(42)
    expect(parsePositiveInt(String(Number.MAX_SAFE_INTEGER))).toBe(Number.MAX_SAFE_INTEGER)
  })

  it('같은 이름이 여러 번 오면 첫 번째 값을 쓴다', () => {
    expect(parsePositiveInt(['3', '4'])).toBe(3)
    expect(parsePositiveInt(['abc', '4'])).toBeNull()
  })

  it.each([
    undefined,
    null,
    '',
    ' ',
    'abc',
    '0',
    '-1',
    '01',
    '1.5',
    '1e3',
    '3abc',
    ' 3',
    '9007199254740993',
  ])('양의 정수가 아니면 null: %s', (value) => {
    expect(parsePositiveInt(value)).toBeNull()
  })
})

describe('parseFlag', () => {
  it('"true"일 때만 켜짐이다 (화면이 만드는 주소의 모양)', () => {
    expect(parseFlag('true')).toBe(true)
    expect(parseFlag(['true', 'false'])).toBe(true)
  })

  it('없거나 다른 표기는 꺼짐이다', () => {
    for (const value of [undefined, null, '', 'false', 'TRUE', '1', 'yes', ['false', 'true']]) {
      expect(parseFlag(value)).toBe(false)
    }
  })
})
