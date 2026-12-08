import { describe, expect, it } from 'vitest'
import { loginQuery, safeRedirect } from '../redirect'

describe('safeRedirect', () => {
  it.each(['/', '/sources', '/sources/3/edit', '/?sourceId=3&q=%EA%B2%BD%EC%A0%9C', '/logins'])(
    '앱 안의 주소 %s는 그대로',
    (value) => {
      expect(safeRedirect(value)).toBe(value)
    },
  )

  it.each([
    ['다른 사이트 (scheme 생략)', '//evil.example.com'],
    ['다른 사이트 (절대 주소)', 'https://evil.example.com/'],
    ['역슬래시 (브라우저는 /로 읽음)', '/\\evil.example.com'],
    ['탭 (브라우저가 지워 //가 됨)', '/\t/evil.example.com'],
    ['줄 바꿈', '/\n/evil.example.com'],
    ['javascript:', 'javascript:alert(1)'],
    ['상대 경로', 'sources'],
    ['빈 값', ''],
    ['로그인 화면 자신', '/login'],
    ['로그인 화면 + 쿼리', '/login?redirect=/sources'],
  ])('%s는 기사 목록으로', (_case, value) => {
    expect(safeRedirect(value)).toBe('/')
  })

  it('없거나 문자열이 아니면 기사 목록으로, 여러 개면 첫 번째', () => {
    expect(safeRedirect(undefined)).toBe('/')
    expect(safeRedirect(null)).toBe('/')
    expect(safeRedirect(['/sources', '/'])).toBe('/sources')
  })
})

describe('loginQuery', () => {
  it('돌아올 주소를 redirect로 담는다. 첫 화면이면 붙이지 않는다', () => {
    expect(loginQuery('/sources?x=1')).toEqual({ redirect: '/sources?x=1' })
    expect(loginQuery('/')).toEqual({})
  })
})
