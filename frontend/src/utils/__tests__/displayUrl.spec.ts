import { describe, expect, it } from 'vitest'
import { toDisplayUrl } from '../displayUrl'

describe('toDisplayUrl', () => {
  it.each([
    ['한글 호스트', 'https://xn--bj0bj06e.kr/rss', 'https://한글.kr/rss'],
    ['한국 최상위 도메인', 'https://xn--bj0bj06e.xn--3e0b707e/', 'https://한글.한국/'],
    [
      '하위 도메인과 포트',
      'http://news.xn--bj0bj06e.xn--3e0b707e:8080/feed',
      'http://news.한글.한국:8080/feed',
    ],
    [
      '사용자 정보는 그대로',
      'https://xn--bj0bj06e@xn--bj0bj06e.kr/',
      'https://xn--bj0bj06e@한글.kr/',
    ],
    ['대문자 XN--', 'https://XN--BJ0BJ06E.kr/rss', 'https://한글.kr/rss'],
    [
      '경로·쿼리·fragment는 글자 그대로',
      'https://xn--bj0bj06e.kr/xn--bj0bj06e?q=%20a#xn--3e0b707e',
      'https://한글.kr/xn--bj0bj06e?q=%20a#xn--3e0b707e',
    ],
    ['쿼리만 있는 주소', 'https://xn--bj0bj06e.kr?q=1', 'https://한글.kr?q=1'],
  ])('바꾼다: %s', (_name, url, expected) => {
    expect(toDisplayUrl(url)).toBe(expected)
  })

  it.each([
    ['punycode가 없는 주소', 'https://news.example.com/rss'],
    ['키릴 문자 라벨 (비슷한 글자 위장, "аррӏе")', 'https://xn--80ak6aa92e.com/'],
    ['한글이 아닌 문자 체계 (중국어)', 'https://xn--ihqwcrb4cv8a8dqg056pqjye.cn/'],
    ['한글과 키릴 문자가 섞인 라벨', 'https://xn--80a9028h.kr/'],
    ['깨진 punycode', 'https://xn--b.kr/'],
    ['빈 punycode 라벨', 'https://xn--.kr/'],
    ['풀면 ASCII뿐인 라벨 ("xn--abc-"는 "abc"와 다른 도메인)', 'https://xn--abc-.kr/'],
    ['URL이 아닌 값', 'xn--bj0bj06e.kr'],
    ['빈 값', ''],
  ])('그대로 둔다: %s', (_name, url) => {
    expect(toDisplayUrl(url)).toBe(url)
  })
})
