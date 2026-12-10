import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import ItemList from '../ItemList.vue'
import ItemCard from '../ItemCard.vue'
import { item } from '@/__tests__/support'
import { ApiError, NetworkError } from '@/api/client'

type Props = InstanceType<typeof ItemList>['$props']

function mountList(props: Partial<Props>) {
  return mount(ItemList, {
    props: { items: [], loading: false, error: null, loaded: true, hasMore: false, ...props },
  })
}

describe('ItemList', () => {
  it('기사를 받은 순서대로 보여 준다', () => {
    const wrapper = mountList({ items: [item(3), item(2), item(1)] })

    expect(wrapper.findAllComponents(ItemCard).map((c) => c.props('item').id)).toEqual([3, 2, 1])
  })

  it('첫 페이지를 불러오는 중이면 안내 문구를 보여 준다', () => {
    const wrapper = mountList({ loading: true, loaded: false })

    expect(wrapper.text()).toContain('불러오는 중…')
    expect(wrapper.get('section').attributes('aria-busy')).toBe('true')
  })

  it('불러왔는데 기사가 없으면 빈 목록 안내를 보여 준다', () => {
    const wrapper = mountList({ loaded: true })

    expect(wrapper.text()).toContain('아직 수집한 기사가 없습니다.')
  })

  it('빈 목록 문구를 바꿀 수 있고, 검색 단어는 기사 카드에 넘긴다', () => {
    const empty = mountList({ loaded: true, emptyMessage: "'경제'에 맞는 기사가 없습니다." })
    expect(empty.text()).toContain("'경제'에 맞는 기사가 없습니다.")
    expect(empty.text()).not.toContain('아직 수집한 기사가 없습니다.')

    const list = mountList({ items: [item(1, { title: '경제 기사' })], highlight: ['경제'] })
    expect(list.get('mark').text()).toBe('경제')
  })

  it('기사마다 그 소스의 라벨을 카드에 넘긴다 (없는 소스는 라벨 없음)', () => {
    const wrapper = mountList({
      items: [
        item(1, { source: { id: 1, name: '뉴스' } }),
        item(2, { source: { id: 2, name: '블로그' } }),
      ],
      labelsBySource: new Map([[1, ['AI', '경제']]]),
    })

    expect(wrapper.findAllComponents(ItemCard).map((c) => c.props('labels'))).toEqual([
      ['AI', '경제'],
      [],
    ])
  })

  it('다음 페이지가 있으면 "더 보기" 버튼을 보여 주고, 누르면 loadMore를 알린다', async () => {
    const wrapper = mountList({ items: [item(1)], hasMore: true })

    await wrapper.get('button.more').trigger('click')

    expect(wrapper.emitted('loadMore')).toHaveLength(1)
  })

  it('다음 페이지를 불러오는 중에는 버튼을 누를 수 없다', () => {
    const wrapper = mountList({ items: [item(1)], hasMore: true, loading: true })

    const button = wrapper.get('button.more')
    expect(button.attributes('disabled')).toBeDefined()
    expect(button.text()).toBe('불러오는 중…')
  })

  it('마지막 페이지면 끝 안내를 보여 준다', () => {
    const wrapper = mountList({ items: [item(1)], hasMore: false })

    expect(wrapper.find('button.more').exists()).toBe(false)
    expect(wrapper.text()).toContain('마지막 기사입니다.')
  })

  it('오류가 나면 서버가 준 문구와 다시 시도 버튼을 보여 준다', async () => {
    const wrapper = mountList({
      loaded: false,
      error: new ApiError(400, { detail: 'cursor가 올바르지 않습니다.' }),
    })

    expect(wrapper.get('[role="alert"]').text()).toContain('cursor가 올바르지 않습니다.')
    await wrapper.get('[role="alert"] button').trigger('click')
    expect(wrapper.emitted('retry')).toHaveLength(1)
  })

  it('더 보기에서 오류가 나도 받은 기사는 그대로 두고 오류를 아래에 보여 준다', () => {
    const wrapper = mountList({ items: [item(1)], hasMore: true, error: new NetworkError(null) })

    expect(wrapper.findAllComponents(ItemCard)).toHaveLength(1)
    expect(wrapper.text()).toContain('서버에 연결할 수 없습니다.')
    expect(wrapper.find('button.more').exists()).toBe(false)
  })

  it('별 버튼에 보일 값과 오류를 기사마다 넘기고, 누르면 그 기사로 toggleBookmark를 알린다', async () => {
    const wrapper = mountList({
      items: [item(2), item(1)],
      isBookmarked: (i) => i.id === 1,
      bookmarkErrors: new Map([[2, '바꾸지 못했습니다.']]),
    })
    const cards = wrapper.findAllComponents(ItemCard)
    expect(cards.map((c) => c.props('bookmarked'))).toEqual([false, true])
    expect(cards.map((c) => c.props('bookmarkError'))).toEqual(['바꾸지 못했습니다.', null])

    await cards[1]!.get('button.bookmark').trigger('click')
    expect(wrapper.emitted('toggleBookmark')).toEqual([[item(1)]])
  })
})
