import { describe, expect, it } from 'vitest'
import { decodePunycode } from '../punycode'

describe('decodePunycode', () => {
  // RFC 3492 7.1절 예시 (몇 개) + 한글 도메인
  it.each([
    [
      '한국어 (RFC 예시 H)',
      '989aomsvi5e83db1d2a355cv1e0vak1dwrv93d5xbh15a0dt30a5jpsd879ccm6fea98c',
      '세계의모든사람들이한국어를이해한다면얼마나좋을까',
    ],
    ['중국어 간체 (B)', 'ihqwcrb4cv8a8dqg056pqjye', '他们为什么不说中文'],
    ['ASCII가 섞인 일본어 (L)', '3B-ww4c5e180e575a65lsy2b', '3年B組金八先生'],
    [
      'ASCII 부분에 하이픈이 여럿 (M)',
      '-with-SUPER-MONKEYS-pc58ag80a8qai00g7n9n',
      '安室奈美恵-with-SUPER-MONKEYS',
    ],
    [
      'ASCII가 대부분인 스페인어 (J)',
      'PorqunopuedensimplementehablarenEspaol-fmd56a',
      'PorquénopuedensimplementehablarenEspañol',
    ],
    ['모두 ASCII (S, 마지막 하이픈이 구분자)', '-> $1.00 <--', '-> $1.00 <-'],
    ['한글 도메인', 'bj0bj06e', '한글'],
    ['한국 최상위 도메인', '3e0b707e', '한국'],
    ['대문자 숫자 자리', 'BJ0BJ06E', '한글'],
  ])('%s', (_name, input, expected) => {
    expect(decodePunycode(input)).toBe(expected)
  })

  it.each([
    ['숫자 자리에 허용되지 않는 글자', 'bj0bj06é'],
    ['구분자 앞에 ASCII가 아닌 글자', 'é-'],
    ['맨 앞의 하이픈은 구분자가 아니라 잘못된 숫자', '-abc'],
    ['숫자가 끝나지 않았는데 입력이 끝남', 'b'],
    ['값이 넘침 (32비트 정수 범위 밖)', 'zz99999999999999'],
    ['값이 JS 수로도 정확하지 않을 만큼 커짐 (Infinity, NaN)', `zz${'9'.repeat(400)}a`],
    ['유니코드 범위(U+10FFFF)를 넘는 글자', 'zz999a'],
  ])('잘못된 입력은 null: %s', (_name, input) => {
    expect(decodePunycode(input)).toBeNull()
  })
})
