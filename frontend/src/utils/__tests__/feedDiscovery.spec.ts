import { describe, expect, it } from 'vitest'
import { ApiError, NetworkError } from '@/api/client'
import type { DiscoveredFeed } from '@/api/types'
import {
  discoverySummary,
  feedLabel,
  feedTypeLabel,
  pickFeed,
  pickMessage,
  toDiscoveryFailure,
} from '../feedDiscovery'

function feed(overrides: Partial<DiscoveredFeed> = {}): DiscoveredFeed {
  return {
    url: 'https://a.example/rss',
    title: '에이 뉴스',
    type: 'RSS',
    registeredSourceId: null,
    ...overrides,
  }
}

function problem(status: number, detail: string, extra: object = {}) {
  return new ApiError(status, { status, title: 'Error', detail, ...extra })
}

describe('pickFeed', () => {
  it('이름이 비었으면 후보 제목으로 채우고, 자동으로 채운 이름임을 기억한다', () => {
    expect(pickFeed(feed(), { url: 'https://a.example', name: '  ', autoName: null })).toEqual({
      url: 'https://a.example/rss',
      name: '에이 뉴스',
      autoName: '에이 뉴스',
    })
  })

  it('자동으로 채운 이름 그대로면 다른 후보를 고를 때 그 후보를 따라간다', () => {
    const state = { url: 'https://a.example/rss', name: '에이 뉴스', autoName: '에이 뉴스' }
    expect(pickFeed(feed({ url: 'https://a.example/atom', title: '에이 Atom' }), state)).toEqual({
      url: 'https://a.example/atom',
      name: '에이 Atom',
      autoName: '에이 Atom',
    })
  })

  it('제목 없는 후보를 고르면 자동으로 채운 이름을 비운다 (앞 후보의 이름이 남지 않게)', () => {
    const state = { url: 'https://a.example/rss', name: '에이 뉴스', autoName: '에이 뉴스' }
    expect(pickFeed(feed({ url: 'https://a.example/atom', title: null }), state)).toEqual({
      url: 'https://a.example/atom',
      name: '',
      autoName: null,
    })
  })

  it('사용자가 쓴 이름은 두고 주소만 바꾼다', () => {
    expect(pickFeed(feed(), { url: '', name: '내 이름', autoName: null })).toEqual({
      url: 'https://a.example/rss',
      name: '내 이름',
      autoName: null,
    })
    // 자동으로 채운 뒤 고친 이름도 사용자 것이다
    expect(pickFeed(feed(), { url: '', name: '에이 뉴스!', autoName: '에이 뉴스' })).toEqual({
      url: 'https://a.example/rss',
      name: '에이 뉴스!',
      autoName: null,
    })
  })

  it('한글 도메인 주소는 한글로 넣는다 (다른 주소 칸과 같은 모양)', () => {
    const state = { url: '', name: '', autoName: null }
    expect(pickFeed(feed({ url: 'https://xn--bj0bj06e.kr/rss' }), state).url).toBe(
      'https://한글.kr/rss',
    )
  })
})

describe('pickMessage', () => {
  it('넣은 피드를 알리고, 이름을 바꿨으면 그것도 알린다', () => {
    expect(pickMessage(feed(), false)).toBe("'에이 뉴스' 피드 주소를 주소 칸에 넣었습니다.")
    expect(pickMessage(feed(), true)).toBe(
      "'에이 뉴스' 피드 주소를 주소 칸에 넣었습니다. 이름도 채웠습니다.",
    )
  })
})

describe('feedLabel, feedTypeLabel', () => {
  it('제목이 없으면 주소(한글 도메인은 한글)로 부른다', () => {
    expect(feedLabel(feed())).toBe('에이 뉴스')
    expect(feedLabel(feed({ title: null, url: 'https://xn--bj0bj06e.kr/rss' }))).toBe(
      'https://한글.kr/rss',
    )
  })

  it('형식 이름', () => {
    expect(feedTypeLabel('RSS')).toBe('RSS')
    expect(feedTypeLabel('ATOM')).toBe('Atom')
  })
})

describe('discoverySummary', () => {
  it('찾은 수를 알리고, 없으면 직접 넣으라고 안내한다', () => {
    expect(discoverySummary({ finalUrl: null, feeds: [feed(), feed()] })).toBe(
      '피드 2개를 찾았습니다.',
    )
    expect(discoverySummary({ finalUrl: null, feeds: [] })).toBe(
      '이 페이지는 피드를 알려 주지 않습니다. 사이트에서 RSS 링크를 찾아 주소 칸에 직접 넣어 주세요.',
    )
  })
})

describe('toDiscoveryFailure', () => {
  it('400 + errors는 칸별 오류로 나눈다', () => {
    const failure = toDiscoveryFailure(
      problem(400, '입력값이 올바르지 않습니다', {
        errors: [{ field: 'url', message: 'http 또는 https URL이어야 합니다' }],
      }),
    )
    expect(failure.kind).toBe('fields')
    expect(failure.kind === 'fields' && failure.fields).toEqual({
      url: 'http 또는 https URL이어야 합니다',
    })
  })

  it('422는 입력을 고치거나 피드 주소를 바로 넣으라고, 본문 있는 502는 다시 시도하라고 한다', () => {
    expect(toDiscoveryFailure(problem(422, '피드도 HTML 페이지도 아님'))).toEqual({
      kind: 'input',
      title: '주소를 확인해 주세요. 피드 주소를 알고 있으면 찾지 않고 바로 등록할 수 있습니다.',
      detail: '피드도 HTML 페이지도 아님',
    })
    expect(toDiscoveryFailure(problem(502, '가져오기 실패 [https://a.example]: HTTP 404'))).toEqual(
      {
        kind: 'remote',
        title: '사이트에서 페이지를 받지 못했습니다. 잠시 후 다시 시도해 주세요.',
        detail: '가져오기 실패 [https://a.example]: HTTP 404',
      },
    )
  })

  it('errors 없는 400은 칸에 붙일 것이 없으므로 서버 문구를 그대로', () => {
    expect(toDiscoveryFailure(problem(400, '본문을 읽을 수 없습니다'))).toEqual({
      kind: 'other',
      title: '본문을 읽을 수 없습니다',
      detail: null,
    })
  })

  it('본문 없는 502와 네트워크 오류는 우리 서버에 닿지 못한 것', () => {
    expect(toDiscoveryFailure(new ApiError(502, null)).kind).toBe('other')
    expect(toDiscoveryFailure(new NetworkError(new TypeError('x')))).toEqual({
      kind: 'other',
      title: '서버에 연결할 수 없습니다.',
      detail: null,
    })
  })
})
