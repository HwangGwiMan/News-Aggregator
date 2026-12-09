import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import SourceCard from '../SourceCard.vue'
import type { SourceRowState } from '@/composables/useSourceActions'
import { source } from '@/__tests__/support'
import { formatDateTime } from '@/utils/formatTime'

// "다음 수집"은 현재 시각과 비교하므로 시각을 고정한다. 타이머는 그대로 두고 Date만 바꾼다.
beforeEach(() => {
  vi.useFakeTimers({ now: new Date('2026-12-04T01:30:00Z'), toFake: ['Date'] })
})
afterEach(() => {
  vi.useRealTimers()
})

// RouterLinkStub: 라우터 없이 RouterLink가 받은 to 값만 확인한다.
function mountCard(...args: Parameters<typeof source>) {
  return mount(SourceCard, {
    props: { source: source(...args) },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
}

function mountWithState(enabled: boolean, state: Partial<SourceRowState> = {}, locked = false) {
  return mount(SourceCard, {
    props: {
      source: source(1, '경향', enabled),
      state: { busy: null, error: null, notice: null, ...state },
      locked,
    },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
}

const button = (wrapper: { findAll: ReturnType<typeof mountCard>['findAll'] }, label: string) =>
  wrapper.findAll('button').find((b) => b.attributes('aria-label') === label)!

const field = (wrapper: ReturnType<typeof mountCard>, label: string) => {
  const dts = wrapper.findAll('dt')
  const index = dts.findIndex((dt) => dt.text() === label)
  return wrapper.findAll('dd')[index]!
}

describe('SourceCard', () => {
  it('이름은 그 소스의 기사 목록 링크다', () => {
    const wrapper = mountCard(3, '뉴스')

    expect(wrapper.getComponent(RouterLinkStub).props('to')).toEqual({
      name: 'items',
      query: { sourceId: '3' },
    })
    expect(wrapper.get('h3').text()).toBe('뉴스')
  })

  it('수집 정보를 보여 준다', () => {
    const wrapper = mountCard(1, '뉴스', true, {
      fetchIntervalMinutes: 90,
      lastFetchedAt: '2026-12-04T01:00:00Z',
      nextFetchAt: '2026-12-04T02:30:00Z',
    })

    expect(field(wrapper, '유형').text()).toBe('RSS')
    expect(field(wrapper, '수집 주기').text()).toBe('1시간 30분')
    expect(field(wrapper, '마지막 수집').text()).toBe(formatDateTime('2026-12-04T01:00:00Z'))
    expect(field(wrapper, '다음 수집').get('time').attributes('datetime')).toBe(
      '2026-12-04T02:30:00Z',
    )
    expect(wrapper.get('.status').text()).toBe('정상')
  })

  it('한글 도메인 주소는 글자만 한글로 보여 주고, 링크는 저장된 주소(punycode) 그대로 쓴다', () => {
    const wrapper = mountCard(1, '한글', true, { url: 'https://xn--bj0bj06e.kr/rss' })

    const link = field(wrapper, '주소').get('a')
    expect(link.text()).toBe('https://한글.kr/rss')
    expect(link.attributes('href')).toBe('https://xn--bj0bj06e.kr/rss')
  })

  it('켜져 있고 다음 수집 시각이 지났으면 "곧 수집"으로 보여 준다', () => {
    const wrapper = mountCard(1, '뉴스', true, { nextFetchAt: '2026-12-04T01:29:00Z' })

    expect(field(wrapper, '다음 수집').text()).toBe('곧 수집 (1분 안)')
  })

  it('아직 수집 전이면 "아직 없음"과 "수집 대기"를 보여 준다', () => {
    const wrapper = mountCard(1, '뉴스')

    expect(field(wrapper, '마지막 수집').text()).toBe('아직 없음')
    expect(wrapper.get('.status').text()).toBe('수집 대기')
  })

  it('꺼진 소스는 다음 수집 시각 대신 "꺼져 있음"을 보여 준다', () => {
    const wrapper = mountCard(1, '뉴스', false)

    expect(field(wrapper, '다음 수집').text()).toBe('꺼져 있음')
    expect(wrapper.get('.status').text()).toBe('꺼짐')
  })

  it('실패 중이면 연속 실패 횟수와 마지막 오류를 글자 그대로 보여 준다', () => {
    const wrapper = mountCard(1, '뉴스', true, {
      consecutiveFailures: 3,
      lastError: 'FetchException: <b>HTTP 503</b>',
    })

    expect(wrapper.get('.status').text()).toBe('실패 중 (3회 연속)')
    expect(wrapper.get('.status').classes()).toContain('failing')
    expect(wrapper.get('.last-error').text()).toContain('FetchException: <b>HTTP 503</b>')
    expect(wrapper.find('.last-error b').exists()).toBe(false)
  })

  it('피드 주소는 새 탭 링크이고, http/https가 아니면 글자로만 보여 준다', () => {
    const ok = mountCard(1, '뉴스')
    const bad = mountCard(2, '이상한 소스', true, { url: 'javascript:alert(1)' })

    const link = field(ok, '주소').get('a')
    expect(link.attributes('href')).toBe('https://source1.example.com/rss')
    expect(link.attributes('rel')).toBe('noopener noreferrer')
    expect(field(bad, '주소').find('a').exists()).toBe(false)
    expect(field(bad, '주소').text()).toBe('javascript:alert(1)')
  })

  it('HTML 소스는 설정된 선택자만 접힌 "선택자 설정"에 글자 그대로 보여 준다', () => {
    const html = mountCard(2, '사이트', true, {
      type: 'HTML',
      html: {
        itemSelector: 'ul.news > li',
        linkSelector: null,
        titleSelector: null,
        summarySelector: '<b>p.lead</b>',
        publishedAtSelector: null,
        timeZone: 'Asia/Seoul',
      },
    })
    const rss = mountCard(1, '피드')

    const details = html.get('details.selectors')
    expect(details.get('summary').text()).toBe('선택자 설정')
    expect(details.attributes('open')).toBeUndefined()
    expect(details.findAll('dt').map((dt) => dt.text())).toEqual(['기사 요소', '요약', '시간대'])
    expect(details.findAll('dd').map((dd) => dd.text())).toEqual([
      'ul.news > li',
      '<b>p.lead</b>',
      'Asia/Seoul',
    ])
    expect(details.find('b').exists()).toBe(false)
    expect(rss.find('details').exists()).toBe(false)
  })

  describe('버튼', () => {
    it('켜진 소스는 "끄기"와 "지금 수집". 이름표에 소스 이름이 들어간다', async () => {
      const wrapper = mountWithState(true)

      await button(wrapper, '경향 끄기').trigger('click')
      await button(wrapper, '경향 지금 수집').trigger('click')

      expect(wrapper.emitted()).toHaveProperty('toggle-enabled')
      expect(wrapper.emitted()).toHaveProperty('fetch-now')
      expect(button(wrapper, '경향 끄기').text()).toBe('끄기')
      expect(wrapper.find('.hint').exists()).toBe(false)
    })

    it('꺼진 소스는 "켜기"만 누를 수 있고, 지금 수집은 막고 이유를 알린다', () => {
      const wrapper = mountWithState(false)

      const fetchNow = button(wrapper, '경향 지금 수집')
      expect(button(wrapper, '경향 켜기').attributes('disabled')).toBeUndefined()
      expect(fetchNow.attributes('disabled')).toBeDefined()
      const hint = wrapper.get('.hint')
      expect(hint.text()).toBe('꺼진 소스는 수집하지 않습니다')
      expect(fetchNow.attributes('aria-describedby')).toBe(hint.attributes('id'))
    })

    it('처리 중이면 그 행의 버튼을 모두 막고 진행 중임을 보여 준다', () => {
      const wrapper = mountWithState(true, { busy: 'toggle' })

      const toggle = button(wrapper, '경향 처리 중…')
      expect(toggle.text()).toBe('처리 중…')
      expect(toggle.attributes('disabled')).toBeDefined()
      expect(button(wrapper, '경향 지금 수집').attributes('disabled')).toBeDefined()
    })

    it('목록을 다시 받는 중(locked)에도 버튼을 막는다', () => {
      const wrapper = mountWithState(true, {}, true)

      expect(wrapper.findAll('button').every((b) => b.attributes('disabled') !== undefined)).toBe(
        true,
      )
    })

    it('안내와 오류를 보여 준다. 오류는 alert로 알린다', () => {
      const ok = mountWithState(true, { notice: '1분 안에 수집됩니다.' })
      const failed = mountWithState(true, { error: '서버에 연결할 수 없습니다.' })

      expect(ok.get('.result .notice').text()).toBe('1분 안에 수집됩니다.')
      expect(failed.get('.result [role="alert"]').text()).toBe('서버에 연결할 수 없습니다.')
      expect(ok.get('.result').attributes('aria-live')).toBe('polite')
    })
  })
})

describe('SourceCard 라벨', () => {
  it('라벨을 칩으로 보여 주고, 누르면 그 라벨의 기사 목록으로 간다', () => {
    const wrapper = mountCard(1, '경향', true, { labels: ['AI', '<b>경제</b>'] })
    const links = wrapper.findAll('.labels a')
    expect(links.map((a) => a.text())).toEqual(['AI', '<b>경제</b>'])
    expect(wrapper.find('.labels b').exists()).toBe(false)
    expect(links[0]!.attributes('aria-label')).toBe('AI 라벨의 기사 보기')
    const stubs = wrapper.findAllComponents(RouterLinkStub)
    expect(stubs.map((link) => link.props('to'))).toContainEqual({
      name: 'items',
      query: { label: 'AI' },
    })
  })

  it('라벨이 없으면 라벨 줄을 그리지 않는다', () => {
    expect(mountCard(1, '경향').find('.labels').exists()).toBe(false)
  })
})
