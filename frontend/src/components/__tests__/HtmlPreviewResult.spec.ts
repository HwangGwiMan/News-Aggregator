import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import HtmlPreviewResult from '../HtmlPreviewResult.vue'
import type { HtmlPreviewArticle, HtmlPreviewResponse } from '@/api/types'

function article(position: number, overrides: Partial<HtmlPreviewArticle> = {}) {
  return {
    position,
    title: `기사 ${position}`,
    url: `https://a.example/${position}`,
    summary: `요약 ${position}`,
    publishedAt: '2026-12-04T01:00:00Z',
    ...overrides,
  }
}

function result(overrides: Partial<HtmlPreviewResponse> = {}): HtmlPreviewResponse {
  return {
    finalUrl: null,
    matchedCount: 2,
    maxItems: 200,
    articleCount: 2,
    articles: [article(1), article(2)],
    skippedCount: 0,
    skipped: [],
    ...overrides,
  }
}

const mountResult = (value: HtmlPreviewResponse) =>
  mount(HtmlPreviewResult, { props: { result: value } })

describe('HtmlPreviewResult', () => {
  it('저장될 기사의 위치, 제목 링크, 주소, 요약, 발행 시각을 보여 준다', () => {
    const wrapper = mountResult(result())

    expect(wrapper.get('h3').text()).toBe('저장될 기사 2개')
    const items = wrapper.findAll('.articles li')
    expect(items).toHaveLength(2)
    const first = items[0]!
    expect(first.get('.position').text()).toBe('1번째')
    const link = first.get('a.title')
    expect(link.text()).toBe('기사 1')
    expect(link.attributes()).toMatchObject({
      href: 'https://a.example/1',
      target: '_blank',
      rel: 'noopener noreferrer',
    })
    expect(first.get('.url').text()).toBe('https://a.example/1')
    expect(first.get('.summary').text()).toBe('요약 1')
    expect(first.get('time').attributes('datetime')).toBe('2026-12-04T01:00:00Z')
    expect(wrapper.text()).not.toContain('앞의')
    expect(wrapper.text()).not.toContain('건너뛸 기사')
  })

  it('외부 글의 HTML은 글자 그대로 보이고, http/https가 아닌 링크는 만들지 않는다', () => {
    const wrapper = mountResult(
      result({
        articles: [
          article(1, {
            title: '<script>alert(1)</script>',
            summary: '<img src=x onerror=alert(1)>',
            url: 'javascript:alert(1)',
          }),
        ],
        articleCount: 1,
      }),
    )

    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.find('a').exists()).toBe(false)
    expect(wrapper.get('.title').text()).toBe('<script>alert(1)</script>')
    expect(wrapper.get('.summary').text()).toBe('<img src=x onerror=alert(1)>')
  })

  it('요약·발행 시각이 없으면 요약을 빼고 "수집 시각으로 표시"라고 알린다', () => {
    const wrapper = mountResult(
      result({ articles: [article(1, { summary: null, publishedAt: null })], articleCount: 1 }),
    )
    expect(wrapper.find('.summary').exists()).toBe(false)
    expect(wrapper.get('.time').text()).toBe('발행 시각 없음 (수집 시각으로 표시됩니다)')
  })

  it('건너뛸 기사는 위치, 이유, 꺼낸 주소(있으면)를 보여 준다', () => {
    const wrapper = mountResult(
      result({
        matchedCount: 4,
        skippedCount: 2,
        skipped: [
          { position: 3, url: null, reason: 'URL 오류 (비어 있음)' },
          { position: 4, url: 'https://a.example/4', reason: '제목 없음' },
        ],
      }),
    )
    const headings = wrapper.findAll('h3').map((h) => h.text())
    expect(headings).toEqual(['저장될 기사 2개', '건너뛸 기사 2개'])
    const rows = wrapper.findAll('.skipped li')
    expect(rows[0]!.text()).toBe('3번째URL 오류 (비어 있음)')
    expect(rows[1]!.get('.url').text()).toBe('https://a.example/4')
    expect(rows[1]!.find('a').exists()).toBe(false)
  })

  it('저장될 기사가 없으면 무엇을 확인할지 알린다', () => {
    const wrapper = mountResult(
      result({
        articleCount: 0,
        articles: [],
        skippedCount: 2,
        skipped: [{ position: 1, url: null, reason: '제목 없음' }],
      }),
    )
    expect(wrapper.get('.empty').text()).toContain('저장될 기사가 없습니다')
  })

  it('목록이 잘려 왔으면 앞의 일부만 보여 준다고 알린다', () => {
    const wrapper = mountResult(
      result({
        matchedCount: 30,
        articleCount: 25,
        skippedCount: 5,
        skipped: [{ position: 3, url: null, reason: '제목 없음' }],
      }),
    )
    expect(wrapper.findAll('.hint').map((p) => p.text())).toEqual([
      '앞의 2개만 보여 줍니다.',
      '앞의 1개만 보여 줍니다.',
    ])
  })

  it('맞은 요소가 한도를 넘으면 앞의 maxItems개만 수집한다고 알린다', () => {
    expect(mountResult(result({ matchedCount: 200 })).text()).not.toContain('실제 수집은')
    const wrapper = mountResult(result({ matchedCount: 350 }))
    expect(wrapper.text()).toContain('맞은 요소가 350개라 실제 수집은 앞의 200개만 합니다.')
  })

  it('리다이렉트됐으면 최종 주소를 알리고, 버튼을 누르면 useFinalUrl을 보낸다', async () => {
    expect(mountResult(result()).find('button').exists()).toBe(false)

    const wrapper = mountResult(result({ finalUrl: 'https://www.a.example/news' }))
    expect(wrapper.get('.note').text()).toContain('https://www.a.example/news(으)로 이동합니다')
    await wrapper.get('button').trigger('click')
    expect(wrapper.emitted('useFinalUrl')).toHaveLength(1)
  })

  it('최종 주소의 한글 도메인은 한글로 알린다', () => {
    const wrapper = mountResult(result({ finalUrl: 'https://xn--bj0bj06e.kr/news' }))
    expect(wrapper.get('.note').text()).toContain('https://한글.kr/news(으)로 이동합니다')
  })
})
