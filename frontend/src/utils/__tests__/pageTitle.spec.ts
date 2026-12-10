import { describe, expect, it } from 'vitest'
import { APP_NAME, documentTitle, itemsTitle } from '../pageTitle'

describe('documentTitle', () => {
  it('화면 이름 뒤에 앱 이름을 붙이고, 없으면 앱 이름만', () => {
    expect(documentTitle('소스 관리')).toBe(`소스 관리 · ${APP_NAME}`)
    expect(documentTitle(undefined)).toBe(APP_NAME)
  })
})

describe('itemsTitle', () => {
  it('즐겨찾기만 보는 중이면 "즐겨찾기"를 넣는다 (값이 "true"일 때만)', () => {
    expect(itemsTitle({ bookmarked: 'true' })).toBe('즐겨찾기 · 기사')
    expect(itemsTitle({ q: '경제', label: 'AI', bookmarked: 'true' })).toBe(
      "'경제' 검색 · 'AI' 라벨 · 즐겨찾기 · 기사",
    )
    expect(itemsTitle({ bookmarked: 'false' })).toBe('기사')
    expect(itemsTitle({ bookmarked: '1' })).toBe('기사')
  })

  it('조건이 없으면 "기사"', () => {
    expect(itemsTitle({})).toBe('기사')
    expect(itemsTitle({ q: '   ', label: '' })).toBe('기사')
  })

  it('검색어와 라벨을 정리한 모양으로 넣는다', () => {
    expect(itemsTitle({ q: ' 경제　　금리 ' })).toBe("'경제 금리' 검색 · 기사")
    expect(itemsTitle({ label: '  AI  ' })).toBe("'AI' 라벨 · 기사")
    expect(itemsTitle({ q: '경제', label: 'AI', sourceId: '3' })).toBe(
      "'경제' 검색 · 'AI' 라벨 · 기사",
    )
  })

  it('같은 이름이 여러 번이면 첫 값을 쓴다 (화면과 같음)', () => {
    expect(itemsTitle({ q: ['경제', '금리'] })).toBe("'경제' 검색 · 기사")
  })

  it('보이지 않는 제어 문자는 빼고, 30자를 넘으면 자른다', () => {
    expect(itemsTitle({ q: '경\u0000제' })).toBe("'경제' 검색 · 기사")
    // 서버가 거절할 만큼 긴 검색어도 화면에 남아 있으므로 제목에 넣는다 (잘라서)
    expect(itemsTitle({ q: '가'.repeat(31) })).toBe(`'${'가'.repeat(30)}…' 검색 · 기사`)
    expect(itemsTitle({ q: '가'.repeat(30) })).toBe(`'${'가'.repeat(30)}' 검색 · 기사`)
    // 문자 수는 코드 포인트로 센다 (이모지를 반으로 자르지 않음)
    expect(itemsTitle({ label: '😀'.repeat(31) })).toBe(`'${'😀'.repeat(30)}…' 라벨 · 기사`)
  })
})
