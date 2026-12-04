import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import SourceCard from '../SourceCard.vue'
import { source } from '@/__tests__/support'
import { formatDateTime } from '@/utils/formatTime'

// RouterLinkStub: 라우터 없이 RouterLink가 받은 to 값만 확인한다.
function mountCard(...args: Parameters<typeof source>) {
  return mount(SourceCard, {
    props: { source: source(...args) },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
}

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
})
