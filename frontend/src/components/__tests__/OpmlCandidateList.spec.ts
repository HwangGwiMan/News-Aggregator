import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import OpmlCandidateList from '../OpmlCandidateList.vue'
import type { OpmlFeed } from '@/api/types'
import type { RegisterState } from '@/utils/opml'

function feed(n: number, overrides: Partial<OpmlFeed> = {}): OpmlFeed {
  return {
    url: `https://f${n}.example/rss`,
    name: `피드 ${n}`,
    labels: [],
    registeredSourceId: null,
    ...overrides,
  }
}

function mountList(
  feeds: OpmlFeed[],
  options: {
    selected?: string[]
    states?: [string, RegisterState][]
    disabled?: boolean
  } = {},
) {
  return mount(OpmlCandidateList, {
    props: {
      feeds,
      selected: new Set(options.selected ?? feeds.map((f) => f.url)),
      states: new Map(options.states ?? []),
      disabled: options.disabled ?? false,
    },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
}

const checkbox = (wrapper: ReturnType<typeof mountList>, index: number) =>
  wrapper.findAll<HTMLInputElement>('input[type="checkbox"]')[index]!

describe('OpmlCandidateList', () => {
  it('후보마다 체크박스와 이름(라벨로 연결), 주소, 라벨을 보여 준다', () => {
    const wrapper = mountList([
      feed(1, { labels: ['AI', '뉴스'] }),
      feed(2, { name: null, url: 'https://xn--bj0bj06e.kr/rss' }),
    ])

    const items = wrapper.findAll('li')
    expect(items).toHaveLength(2)
    const first = items[0]!
    const box = first.get('input[type="checkbox"]')
    expect(first.get(`label[for="${box.attributes('id')}"]`).text()).toBe('피드 1')
    expect(first.get('.url').text()).toBe('https://f1.example/rss')
    expect(first.findAll('.label-chip').map((c) => c.text())).toEqual(['AI', '뉴스'])
    expect(first.get('.labels').text()).toContain('라벨:')
    // 이름이 없으면 호스트, 한글 도메인은 한글로
    expect(items[1]!.get('label').text()).toBe('한글.kr')
    expect(items[1]!.get('.url').text()).toBe('https://한글.kr/rss')
    expect(items[1]!.find('.labels').exists()).toBe(false)
  })

  it('체크박스로 고르고 빼면 고른 주소 묶음을 새로 만들어 알린다', async () => {
    const wrapper = mountList([feed(1), feed(2)], { selected: ['https://f1.example/rss'] })

    expect(checkbox(wrapper, 0).element.checked).toBe(true)
    expect(checkbox(wrapper, 1).element.checked).toBe(false)
    await checkbox(wrapper, 1).setValue(true)
    await checkbox(wrapper, 0).setValue(false)

    const updates = wrapper.emitted<[Set<string>]>('update:selected')!
    expect([...updates[0]![0]]).toEqual(['https://f1.example/rss', 'https://f2.example/rss'])
    expect([...updates[1]![0]]).toEqual(['https://f2.example/rss'])
  })

  it('이미 등록된 후보는 고를 수 없고 그 소스로 가는 링크를 단다', () => {
    const wrapper = mountList([feed(1, { registeredSourceId: 4 })])

    expect(checkbox(wrapper, 0).element.checked).toBe(false)
    expect(checkbox(wrapper, 0).attributes('disabled')).toBeDefined()
    expect(wrapper.get('.state').text()).toContain('이미 등록됨')
    const link = wrapper.getComponent(RouterLinkStub)
    expect(link.props('to')).toEqual({ name: 'source-edit', params: { id: 4 } })
    expect(link.attributes('aria-label')).toBe("'피드 1' 등록된 소스 보기")
  })

  it('등록 상태를 그 줄에 보여 준다: 등록 중, 등록함(링크, 다시 고를 수 없음), 실패(다시 고를 수 있음)', () => {
    const wrapper = mountList([feed(1), feed(2), feed(3)], {
      states: [
        ['https://f1.example/rss', { status: 'registering' }],
        ['https://f2.example/rss', { status: 'registered', sourceId: 12 }],
        ['https://f3.example/rss', { status: 'failed', message: '이미 등록된 주소입니다.' }],
      ],
    })

    const items = wrapper.findAll('li')
    expect(items[0]!.get('.state').text()).toBe('등록 중…')
    expect(items[1]!.get('.state').text()).toContain('✓ 등록함')
    const link = items[1]!.getComponent(RouterLinkStub)
    expect(link.props('to')).toEqual({ name: 'source-edit', params: { id: 12 } })
    expect(link.attributes('aria-label')).toBe("'피드 2' 등록한 소스 보기")
    expect(checkbox(wrapper, 1).element.checked).toBe(false)
    expect(checkbox(wrapper, 1).attributes('disabled')).toBeDefined()
    expect(items[2]!.get('.state').text()).toBe('등록하지 못함: 이미 등록된 주소입니다.')
    expect(checkbox(wrapper, 2).element.checked).toBe(true)
    expect(checkbox(wrapper, 2).attributes('disabled')).toBeUndefined()
  })

  it('등록하는 동안에는 모두 막는다', () => {
    const wrapper = mountList([feed(1), feed(2)], { disabled: true })
    expect(wrapper.findAll('input').every((i) => i.attributes('disabled') !== undefined)).toBe(true)
  })

  it('파일에서 온 글은 글자 그대로 보여 준다 (HTML로 해석하지 않음)', () => {
    const wrapper = mountList([
      feed(1, { name: '<img src=x onerror=alert(1)>', labels: ['<b>x</b>'] }),
    ])
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.find('b').exists()).toBe(false)
    expect(wrapper.get('label').text()).toBe('<img src=x onerror=alert(1)>')
  })
})
