import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  item,
  itemQueries,
  jsonResponse,
  mountApp,
  problemResponse,
  source,
  stubServer,
} from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
})

/** 소스 1(뉴스), 2(블로그). 기사는 요청한 소스의 것, 검색어 단어가 모두 제목에 든 것만 돌려준다 */
function stubNewsServer() {
  return stubServer({
    sources: () => jsonResponse([source(1, '뉴스'), source(2, '블로그')]),
    items: (query) => {
      const all = [
        item(10, { title: '뉴스 기사', source: { id: 1, name: '뉴스' } }),
        item(20, { title: '블로그 글', source: { id: 2, name: '블로그' } }),
      ]
      const words = query.q ? query.q.split(' ') : []
      const items = all
        .filter((i) => !query.sourceId || String(i.source.id) === query.sourceId)
        .filter((i) => words.every((word) => i.title.includes(word)))
      return jsonResponse({ items, nextCursor: null })
    },
  })
}

const titles = (wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper']) =>
  wrapper.findAll('article h2').map((h) => h.text())

describe('ItemsView', () => {
  it('주소의 sourceId로 그 소스의 기사를 불러오고 필터에도 표시한다', async () => {
    const fetch = stubNewsServer()
    const { wrapper } = await mountApp('/?sourceId=2')

    expect(itemQueries(fetch)).toEqual([{ sourceId: '2' }])
    expect(titles(wrapper)).toEqual(['블로그 글'])
    expect((wrapper.get('select').element as HTMLSelectElement).selectedOptions[0]!.text).toBe(
      '블로그',
    )
  })

  it('소스를 고르면 주소가 바뀌고, "전체"를 고르면 주소에서 빠진다', async () => {
    const fetch = stubNewsServer()
    const { wrapper, router } = await mountApp('/')

    await wrapper.get('select').setValue('2')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/?sourceId=2')
    expect(titles(wrapper)).toEqual(['블로그 글'])

    const select = wrapper.get('select')
    ;(select.element as HTMLSelectElement).selectedIndex = 0 // "전체"
    await select.trigger('change')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/')
    expect(itemQueries(fetch)).toEqual([{}, { sourceId: '2' }, {}])
  })

  it('뒤로 가기로 이전 필터의 목록으로 돌아간다', async () => {
    stubNewsServer()
    const { wrapper, router } = await mountApp('/')
    await wrapper.get('select').setValue('2')
    await flushPromises()

    router.back()
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/')
    expect(titles(wrapper)).toEqual(['뉴스 기사', '블로그 글'])
  })

  it.each(['abc', '-1', '0', '1.5', '3abc', '99999999999999999999'])(
    '주소의 sourceId가 잘못됐으면(%s) 전체 목록을 보여 주고 주소에서도 지운다',
    async (bad) => {
      const fetch = stubNewsServer()
      const { router } = await mountApp(`/?sourceId=${bad}`)

      expect(itemQueries(fetch)).toEqual([{}])
      expect(router.currentRoute.value.fullPath).toBe('/')
    },
  )

  it('주소의 소스가 목록에 없으면 필터에 "소스 #id"로 보여 준다', async () => {
    stubNewsServer()
    const { wrapper } = await mountApp('/?sourceId=99')

    expect((wrapper.get('select').element as HTMLSelectElement).selectedOptions[0]!.text).toBe(
      '소스 #99',
    )
    expect(wrapper.text()).toContain('아직 수집한 기사가 없습니다.')
  })

  it('소스 목록을 불러오지 못해도 기사 목록은 보여 준다', async () => {
    stubServer({
      sources: () => problemResponse(500, '서버 오류'),
      items: () => jsonResponse({ items: [item(10)], nextCursor: null }),
    })
    const { wrapper } = await mountApp('/')

    expect(wrapper.text()).toContain('소스 목록을 불러오지 못했습니다.')
    expect(wrapper.findAll('article')).toHaveLength(1)
  })

  describe('검색', () => {
    it('검색어를 보내면 주소(?q=)가 바뀌고 소스 조건과 함께 검색한다', async () => {
      const fetch = stubNewsServer()
      const { wrapper, router } = await mountApp('/?sourceId=1')

      await wrapper.get('#item-search').setValue(' 뉴스  기사 ')
      await wrapper.get('form[role="search"]').trigger('submit')
      await flushPromises()

      expect(router.currentRoute.value.query).toEqual({ sourceId: '1', q: '뉴스 기사' })
      expect(itemQueries(fetch)).toEqual([{ sourceId: '1' }, { sourceId: '1', q: '뉴스 기사' }])
      expect(titles(wrapper)).toEqual(['뉴스 기사'])
      expect(wrapper.findAll('article h2 mark').map((m) => m.text())).toEqual(['뉴스', '기사'])
      expect(wrapper.get('.search-status').text()).toContain("'뉴스 기사' 검색 결과")
    })

    it('주소로 들어오면 검색 칸을 채우고, 소스를 바꿔도 검색어는 남는다', async () => {
      const fetch = stubNewsServer()
      const { wrapper, router } = await mountApp('/?q=글')

      expect((wrapper.get('#item-search').element as HTMLInputElement).value).toBe('글')
      expect(titles(wrapper)).toEqual(['블로그 글'])

      await wrapper.get('select').setValue('2')
      await flushPromises()

      expect(router.currentRoute.value.query).toEqual({ q: '글', sourceId: '2' })
      expect(itemQueries(fetch)).toEqual([{ q: '글' }, { q: '글', sourceId: '2' }])
    })

    it('맞는 기사가 없으면 검색어를 넣어 알린다', async () => {
      stubNewsServer()
      const { wrapper } = await mountApp('/?q=없는말')

      expect(wrapper.text()).toContain("'없는말'에 맞는 기사가 없습니다.")
      expect(wrapper.text()).not.toContain('아직 수집한 기사가 없습니다.')
    })

    it('"검색 지우기"는 주소에서 검색어만 지우고, 뒤로 가기로 검색 결과로 돌아간다', async () => {
      stubNewsServer()
      const { wrapper, router } = await mountApp('/?sourceId=1&q=뉴스')

      await wrapper.get('.search-status button').trigger('click')
      await flushPromises()

      expect(router.currentRoute.value.query).toEqual({ sourceId: '1' })
      expect(wrapper.get('.search-status').text()).toBe('')
      expect((wrapper.get('#item-search').element as HTMLInputElement).value).toBe('')

      router.back()
      await flushPromises()
      expect(router.currentRoute.value.query).toEqual({ sourceId: '1', q: '뉴스' })
      expect((wrapper.get('#item-search').element as HTMLInputElement).value).toBe('뉴스')
    })

    it('주소의 검색어는 정리한 모양으로 바꾸고, 공백뿐이면 지운다 (기록을 남기지 않음)', async () => {
      const fetch = stubNewsServer()
      const { router } = await mountApp('/?q=%20뉴스%20%20기사%20&sourceId=abc')

      expect(router.currentRoute.value.query).toEqual({ q: '뉴스 기사' })
      expect(itemQueries(fetch)).toEqual([{ q: '뉴스 기사' }])

      await router.push('/?q=%20%20')
      await flushPromises()
      expect(router.currentRoute.value.fullPath).toBe('/')
    })

    it('주소의 검색어가 한도를 넘으면 요청하지 않고 고칠 수 있게 알린다', async () => {
      const fetch = stubNewsServer()
      const { wrapper, router } = await mountApp('/?q=a b c d e f')

      expect(itemQueries(fetch)).toEqual([])
      expect(router.currentRoute.value.query).toEqual({ q: 'a b c d e f' })
      expect(wrapper.get('#item-search-message').text()).toBe(
        '검색어는 5단어까지 넣을 수 있습니다. (지금 6단어)',
      )
      expect(wrapper.text()).toContain('검색어를 고친 뒤 다시 검색해 주세요.')
      expect(wrapper.find('article').exists()).toBe(false)

      await wrapper.get('#item-search').setValue('a b')
      await wrapper.get('form[role="search"]').trigger('submit')
      await flushPromises()
      expect(itemQueries(fetch)).toEqual([{ q: 'a b' }])
    })
  })
})
