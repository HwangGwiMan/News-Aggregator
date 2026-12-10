import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import ItemCard from '../ItemCard.vue'
import { item } from '@/__tests__/support'
import { formatDateTime } from '@/utils/formatTime'

describe('ItemCard', () => {
  it('제목은 원문을 새 탭으로 여는 링크이고, 열린 페이지가 이 화면에 접근하지 못하게 한다', () => {
    const wrapper = mount(ItemCard, { props: { item: item(1) } })

    const link = wrapper.get('h3 a')
    expect(link.text()).toBe('기사 1')
    expect(link.attributes('href')).toBe('https://news.example.com/1')
    expect(link.attributes('target')).toBe('_blank')
    expect(link.attributes('rel')).toBe('noopener noreferrer')
  })

  it('검색 단어를 제목과 요약에서 <mark>로 표시하고, 글자는 그대로 둔다', () => {
    const wrapper = mount(ItemCard, {
      props: {
        item: item(1, { title: '한국경제와 금리', summary: '<b>경제</b> 전망' }),
        highlight: ['경제', '금리'],
      },
    })

    expect(wrapper.get('h3 a').text()).toBe('한국경제와 금리')
    expect(wrapper.findAll('h3 mark').map((m) => m.text())).toEqual(['경제', '금리'])
    // 요약에 섞인 HTML도 강조할 때 태그가 되지 않는다.
    expect(wrapper.get('.summary').text()).toBe('<b>경제</b> 전망')
    expect(wrapper.findAll('.summary mark').map((m) => m.text())).toEqual(['경제'])
    expect(wrapper.find('b').exists()).toBe(false)
  })

  it('검색 단어가 없으면 강조하지 않는다', () => {
    const wrapper = mount(ItemCard, { props: { item: item(1) } })

    expect(wrapper.find('mark').exists()).toBe(false)
  })

  it('제목·요약·작성자·소스 이름에 섞인 HTML은 글자 그대로 보인다', () => {
    const script = '<script>alert(1)</script>'
    const wrapper = mount(ItemCard, {
      props: {
        item: item(1, {
          title: `제목 ${script}`,
          summary: `<img src=x onerror=alert(1)>요약`,
          author: `<b>기자</b>`,
          source: { id: 1, name: `<i>소스</i>` },
        }),
      },
    })

    expect(wrapper.get('h3').text()).toBe(`제목 ${script}`)
    expect(wrapper.get('.summary').text()).toBe('<img src=x onerror=alert(1)>요약')
    expect(wrapper.get('.author').text()).toBe('<b>기자</b>')
    expect(wrapper.get('.source').text()).toBe('<i>소스</i>')
    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.find('b').exists()).toBe(false)
    expect(wrapper.find('i').exists()).toBe(false)
  })

  it('http/https가 아닌 주소는 링크로 만들지 않는다', () => {
    const wrapper = mount(ItemCard, { props: { item: item(1, { url: 'javascript:alert(1)' }) } })

    expect(wrapper.find('a').exists()).toBe(false)
    expect(wrapper.get('h3').text()).toBe('기사 1')
  })

  it('표시 시각을 브라우저 시간대로 보여 주고, 기계가 읽을 원래 값도 남긴다', () => {
    const wrapper = mount(ItemCard, { props: { item: item(1) } })

    const time = wrapper.get('time')
    expect(time.attributes('datetime')).toBe('2026-12-04T01:00:00Z')
    expect(time.text()).toBe(formatDateTime('2026-12-04T01:00:00Z'))
  })

  it('발행 시각이 없어 수집 시각을 보여 줄 때만 "수집" 표시를 붙인다', () => {
    const published = mount(ItemCard, { props: { item: item(1) } })
    const collectedOnly = mount(ItemCard, {
      props: {
        item: item(2, { publishedAt: null, displayAt: '2026-12-04T01:05:00Z' }),
      },
    })

    expect(published.find('.badge').exists()).toBe(false)
    expect(collectedOnly.get('.badge').text()).toBe('수집')
  })

  it('요약과 작성자는 있을 때만 보여 준다', () => {
    const wrapper = mount(ItemCard, { props: { item: item(1, { summary: null, author: null }) } })

    expect(wrapper.find('.summary').exists()).toBe(false)
    expect(wrapper.find('.author').exists()).toBe(false)
    expect(wrapper.get('.source').text()).toBe('뉴스')
  })

  it('소스의 라벨을 소스 이름 옆에 글자 그대로 보여 주고, 화면 낭독기에는 "라벨:"을 먼저 읽힌다', () => {
    const wrapper = mount(ItemCard, {
      props: { item: item(1), labels: ['AI', '<b>경제</b>'] },
    })

    expect(wrapper.findAll('.labels .label-chip').map((c) => c.text())).toEqual([
      'AI',
      '<b>경제</b>',
    ])
    expect(wrapper.get('.labels .visually-hidden').text()).toBe('라벨:')
    expect(wrapper.find('b').exists()).toBe(false)
  })

  it('라벨이 없으면 라벨 자리를 그리지 않는다', () => {
    expect(
      mount(ItemCard, { props: { item: item(1) } })
        .find('.labels')
        .exists(),
    ).toBe(false)
    expect(
      mount(ItemCard, { props: { item: item(1), labels: [] } })
        .find('.labels')
        .exists(),
    ).toBe(false)
  })

  describe('즐겨찾기', () => {
    const star = (wrapper: ReturnType<typeof mount>) => wrapper.get('button.bookmark')

    it('토글 버튼 이름에 기사 제목을 넣고, 눌린 상태를 aria-pressed와 별 모양으로 보여 준다', () => {
      const off = mount(ItemCard, { props: { item: item(1, { title: '경제 기사' }) } })
      expect(star(off).attributes('aria-label')).toBe('경제 기사 즐겨찾기')
      expect(star(off).attributes('aria-pressed')).toBe('false')
      expect(star(off).text()).toBe('☆')
      expect(star(off).attributes('type')).toBe('button')

      const on = mount(ItemCard, { props: { item: item(1, { bookmarked: true }) } })
      expect(star(on).attributes('aria-pressed')).toBe('true')
      expect(star(on).text()).toBe('★')
      expect(star(on).attributes('title')).toBe('즐겨찾기에서 빼기')
    })

    it('보일 값(bookmarked)을 주면 기사의 값보다 그것을 쓴다 (응답 전에 바로 바뀜)', () => {
      const wrapper = mount(ItemCard, {
        props: { item: item(1, { bookmarked: true }), bookmarked: false },
      })
      expect(star(wrapper).attributes('aria-pressed')).toBe('false')
    })

    it('누르면 toggleBookmark를 알리고, 오류가 있으면 role="alert"로 보여 준다', async () => {
      const wrapper = mount(ItemCard, {
        props: { item: item(1), bookmarkError: '즐겨찾기를 바꾸지 못했습니다.' },
      })
      await star(wrapper).trigger('click')

      expect(wrapper.emitted('toggleBookmark')).toEqual([[]])
      expect(wrapper.get('[role="alert"]').text()).toBe('즐겨찾기를 바꾸지 못했습니다.')
      expect(
        mount(ItemCard, { props: { item: item(1) } })
          .find('[role="alert"]')
          .exists(),
      ).toBe(false)
    })
  })
})
