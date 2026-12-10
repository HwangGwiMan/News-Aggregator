import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import FeedDiscoveryResult from '../FeedDiscoveryResult.vue'
import type { DiscoveredFeed, FeedDiscoveryResponse } from '@/api/types'

function feed(overrides: Partial<DiscoveredFeed> = {}): DiscoveredFeed {
  return {
    url: 'https://a.example/rss',
    title: '에이 뉴스',
    type: 'RSS',
    registeredSourceId: null,
    ...overrides,
  }
}

function mountResult(
  result: FeedDiscoveryResponse,
  props: { searchedUrl?: string; currentUrl?: string } = {},
) {
  return mount(FeedDiscoveryResult, {
    props: {
      result,
      searchedUrl: props.searchedUrl ?? 'https://a.example',
      currentUrl: props.currentUrl ?? 'https://a.example',
    },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
}

describe('FeedDiscoveryResult', () => {
  it('찾은 주소를 제목에, 후보마다 이름·형식·주소를 보여 준다', () => {
    const wrapper = mountResult({
      finalUrl: null,
      feeds: [feed(), feed({ url: 'https://a.example/atom', title: null, type: 'ATOM' })],
    })

    expect(wrapper.get('h3').text()).toBe('https://a.example에서 찾은 피드')
    const items = wrapper.findAll('li')
    expect(items).toHaveLength(2)
    expect(items[0]!.get('.title').text()).toBe('에이 뉴스')
    expect(items[0]!.get('.type').text()).toBe('RSS')
    expect(items[0]!.get('.url').text()).toBe('https://a.example/rss')
    // 제목이 없으면 주소로 부른다
    expect(items[1]!.get('.title').text()).toBe('https://a.example/atom')
    expect(items[1]!.get('.type').text()).toBe('Atom')
  })

  it('이동한 페이지면 제목에 알리고, 한글 도메인은 한글로 보여 준다', () => {
    const wrapper = mountResult(
      {
        finalUrl: 'https://www.xn--bj0bj06e.kr/',
        feeds: [feed({ url: 'https://xn--bj0bj06e.kr/rss', title: null })],
      },
      { searchedUrl: 'http://xn--bj0bj06e.kr' },
    )

    expect(wrapper.get('h3').text()).toBe(
      'http://한글.kr에서 찾은 피드 (https://www.한글.kr/(으)로 이동한 페이지)',
    )
    expect(wrapper.get('li .url').text()).toBe('https://한글.kr/rss')
    expect(wrapper.get('li .title').text()).toBe('https://한글.kr/rss')
  })

  it('"이 피드 쓰기"를 누르면 그 후보를 알리고, 주소 칸에 든 후보에는 표시를 붙인다', async () => {
    const first = feed()
    const second = feed({ url: 'https://xn--bj0bj06e.kr/rss', title: '한글 뉴스' })
    const wrapper = mountResult(
      { finalUrl: null, feeds: [first, second] },
      { currentUrl: 'https://한글.kr/rss' },
    )

    const buttons = wrapper.findAll('button')
    expect(buttons.map((b) => b.attributes('aria-label'))).toEqual([
      "'에이 뉴스' 피드 쓰기",
      "'한글 뉴스' 피드 쓰기",
    ])
    expect(buttons.map((b) => b.attributes('type'))).toEqual(['button', 'button'])
    await buttons[0]!.trigger('click')
    expect(wrapper.emitted('pick')).toEqual([[first]])

    // 주소 칸 값은 한글 모양이라 후보 주소도 같은 모양으로 바꿔 비교한다
    const items = wrapper.findAll('li')
    expect(items[0]!.find('.chosen').exists()).toBe(false)
    expect(items[1]!.get('.chosen').text()).toBe('✓ 주소 칸에 넣음')
  })

  it('이미 등록된 후보는 고르는 버튼 대신 그 소스로 가는 링크', () => {
    const wrapper = mountResult({
      finalUrl: null,
      feeds: [feed({ registeredSourceId: 7 })],
    })

    expect(wrapper.find('button').exists()).toBe(false)
    expect(wrapper.get('.registered').text()).toBe('이미 등록됨')
    const link = wrapper.getComponent(RouterLinkStub)
    expect(link.props('to')).toEqual({ name: 'source-edit', params: { id: 7 } })
    expect(link.attributes('aria-label')).toBe("'에이 뉴스' 등록된 소스 보기")
  })

  it('외부 글은 글자 그대로 보여 준다 (HTML로 해석하지 않음)', () => {
    const wrapper = mountResult({
      finalUrl: null,
      feeds: [feed({ title: '<img src=x onerror=alert(1)>' })],
    })

    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.get('.title').text()).toBe('<img src=x onerror=alert(1)>')
  })
})
