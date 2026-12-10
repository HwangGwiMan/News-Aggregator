import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  item,
  itemQueries,
  jsonResponse,
  mountApp,
  problemResponse,
  noContentResponse,
  queryOf,
  source,
  stubApi,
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
  wrapper.findAll('article h3').map((h) => h.text())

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
      expect(wrapper.findAll('article h3 mark').map((m) => m.text())).toEqual(['뉴스', '기사'])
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

    it('주소의 검색어에 제어 문자가 있으면 요청하지 않는다 (서버가 400으로 거절)', async () => {
      const fetch = stubNewsServer()
      const { wrapper } = await mountApp('/?q=%E2%80%8B%00')

      expect(itemQueries(fetch)).toEqual([])
      expect(wrapper.get('#item-search-message').text()).toBe(
        '검색어에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다.',
      )
      expect(wrapper.text()).toContain('검색어를 고친 뒤 다시 검색해 주세요.')
    })
  })

  describe('라벨', () => {
    /** 소스 1(뉴스: AI·경제), 2(블로그: AI), 3(일기: 라벨 없음). 기사는 라벨이 붙은 소스의 것만 돌려준다 */
    function stubLabelServer(options: { labels?: () => Response } = {}) {
      const sources = [
        source(1, '뉴스', true, { labels: ['AI', '경제'] }),
        source(2, '블로그', true, { labels: ['AI'] }),
        source(3, '일기'),
      ]
      return stubServer({
        sources: () => jsonResponse(sources),
        labels:
          options.labels ??
          (() =>
            jsonResponse([
              { name: 'AI', sourceCount: 2 },
              { name: '경제', sourceCount: 1 },
            ])),
        items: (query) => {
          const all = sources.map((s) =>
            item(s.id * 10, { title: `${s.name} 기사`, source: { id: s.id, name: s.name } }),
          )
          const items = all
            .filter((i) => !query.sourceId || String(i.source.id) === query.sourceId)
            .filter(
              (i) =>
                !query.label ||
                sources.find((s) => s.id === i.source.id)!.labels.includes(query.label),
            )
          return jsonResponse({ items, nextCursor: null })
        },
      })
    }

    const chips = (wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper']) =>
      wrapper
        .findAll('.label-filter button')
        .map((b) => (b.attributes('aria-pressed') === 'true' ? `[${b.text()}]` : b.text()))

    it('주소의 label로 그 라벨이 붙은 소스의 기사를 불러오고, 칩이 눌린 상태다', async () => {
      const fetch = stubLabelServer()
      const { wrapper } = await mountApp('/?label=경제')

      expect(itemQueries(fetch)).toEqual([{ label: '경제' }])
      expect(titles(wrapper)).toEqual(['뉴스 기사'])
      expect(chips(wrapper)).toEqual(['전체', 'AI', '[경제]'])
    })

    it('기사 카드에 소스의 라벨을 보여 준다', async () => {
      stubLabelServer()
      const { wrapper } = await mountApp('/')

      expect(
        wrapper.findAll('article').map((a) => a.findAll('.label-chip').map((c) => c.text())),
      ).toEqual([['AI', '경제'], ['AI'], []])
    })

    it('칩을 누르면 주소(?label=)가 바뀌고 소스·검색 조건과 함께 쓴다. 다시 누르면 빠진다', async () => {
      const fetch = stubLabelServer()
      const { wrapper, router } = await mountApp('/?sourceId=1&q=기사')
      const chip = (text: string) =>
        wrapper.findAll('.label-filter button').find((b) => b.text() === text)!

      await chip('AI').trigger('click')
      await flushPromises()
      expect(router.currentRoute.value.query).toEqual({ sourceId: '1', q: '기사', label: 'AI' })
      expect(chips(wrapper)).toEqual(['전체', '[AI]', '경제'])

      await chip('AI').trigger('click')
      await flushPromises()
      expect(router.currentRoute.value.query).toEqual({ sourceId: '1', q: '기사' })
      expect(itemQueries(fetch)).toEqual([
        { sourceId: '1', q: '기사' },
        { sourceId: '1', q: '기사', label: 'AI' },
        { sourceId: '1', q: '기사' },
      ])

      router.back()
      await flushPromises()
      expect(router.currentRoute.value.query).toEqual({ sourceId: '1', q: '기사', label: 'AI' })
      expect(chips(wrapper)).toEqual(['전체', '[AI]', '경제'])
    })

    it('주소의 라벨은 정리한 모양으로 바꾸고, 공백뿐이면 지운다 (다른 조건과 한 번에)', async () => {
      const fetch = stubLabelServer()
      const { router } = await mountApp('/?label=%20AI%20&q=%20기사%20&sourceId=abc')

      expect(router.currentRoute.value.query).toEqual({ label: 'AI', q: '기사' })
      expect(itemQueries(fetch)).toEqual([{ label: 'AI', q: '기사' }])

      await router.push('/?label=%20%20')
      await flushPromises()
      expect(router.currentRoute.value.fullPath).toBe('/')
    })

    it('주소의 라벨을 쓸 수 없으면 요청하지 않고 알리며, "라벨 조건 지우기"로 지운다', async () => {
      const fetch = stubLabelServer()
      const long = '가'.repeat(31)
      const { wrapper, router } = await mountApp(`/?label=${long}&q=기사`)

      expect(itemQueries(fetch)).toEqual([])
      expect(router.currentRoute.value.query).toEqual({ label: long, q: '기사' })
      expect(wrapper.text()).toContain(
        '주소의 라벨 조건을 쓸 수 없습니다. 라벨은 30자까지 쓸 수 있습니다. (지금 31자)',
      )
      expect(chips(wrapper)).toEqual(['전체', 'AI', '경제']) // 어느 것도 눌리지 않음
      expect(wrapper.find('article').exists()).toBe(false)

      await wrapper
        .findAll('button')
        .find((b) => b.text() === '라벨 조건 지우기')!
        .trigger('click')
      await flushPromises()
      expect(router.currentRoute.value.query).toEqual({ q: '기사' })
      expect(itemQueries(fetch)).toEqual([{ q: '기사' }])
    })

    it('라벨에 제어 문자가 있으면 요청하지 않는다', async () => {
      const fetch = stubLabelServer()
      const { wrapper } = await mountApp('/?label=A%00I')

      expect(itemQueries(fetch)).toEqual([])
      expect(wrapper.text()).toContain('라벨에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다.')
    })

    it('없는 라벨은 칩으로 따로 보여 주고, 라벨을 넣어 빈 목록을 알린다', async () => {
      stubLabelServer()
      const { wrapper } = await mountApp('/?label=지운라벨')

      expect(chips(wrapper)).toEqual(['전체', '[지운라벨]', 'AI', '경제'])
      expect(wrapper.text()).toContain("'지운라벨' 라벨이 붙은 소스의 기사가 없습니다.")
    })

    it('라벨 목록을 불러오지 못해도 주소의 라벨로 거른 기사 목록은 보여 준다', async () => {
      const fetch = stubLabelServer({ labels: () => problemResponse(500, '서버 오류') })
      const { wrapper } = await mountApp('/?label=AI')

      expect(wrapper.text()).toContain('라벨 목록을 불러오지 못했습니다.')
      expect(chips(wrapper)).toEqual(['전체', '[AI]'])
      expect(itemQueries(fetch)).toEqual([{ label: 'AI' }])
      expect(titles(wrapper)).toEqual(['뉴스 기사', '블로그 기사'])
    })

    it('라벨을 쓰지 않으면(라벨 0개) 라벨 필터를 그리지 않는다', async () => {
      stubNewsServer()
      const { wrapper } = await mountApp('/')

      expect(wrapper.find('.label-filter').exists()).toBe(false)
    })
  })
})

describe('ItemsView (즐겨찾기)', () => {
  /** 기사 1(즐겨찾기), 2. 즐겨찾기를 바꾸면 서버 상태도 바뀌고, ?bookmarked=true면 즐겨찾기한 기사만 */
  function stubBookmarkServer() {
    const items = [item(2, { title: '기사 2' }), item(1, { title: '기사 1', bookmarked: true })]
    const calls = stubApi(({ method, path }) => {
      if (path.startsWith('/api/sources')) return jsonResponse([source(1, '뉴스')])
      const mark = /^\/api\/items\/(\d+)\/bookmark$/.exec(path)
      if (mark) {
        const target = items.find((i) => i.id === Number(mark[1]))!
        target.bookmarked = method === 'PUT'
        return noContentResponse()
      }
      if (path.startsWith('/api/items')) {
        const only = queryOf(path).bookmarked === 'true'
        return jsonResponse({
          items: items.filter((i) => !only || i.bookmarked).map((i) => ({ ...i })),
          nextCursor: null,
        })
      }
      throw new Error(`예상하지 못한 요청: ${method} ${path}`)
    })
    return { calls, items }
  }

  const stars = (wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper']) =>
    wrapper
      .findAll('article button.bookmark')
      .map((b) => (b.attributes('aria-pressed') === 'true' ? '★' : '☆'))
  const filterButton = (wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper']) =>
    wrapper.get('.bookmark-filter button')
  const itemRequests = (calls: { method: string; path: string }[]) =>
    calls
      .filter((c) => c.method === 'GET' && c.path.startsWith('/api/items'))
      .map((c) => {
        const query = queryOf(c.path)
        delete query.size
        return query
      })

  it('별을 누르면 바로 바뀌고 PUT·DELETE를 보낸다', async () => {
    const { calls } = stubBookmarkServer()
    const { wrapper } = await mountApp('/')
    expect(stars(wrapper)).toEqual(['☆', '★'])

    const buttons = wrapper.findAll('article button.bookmark')
    await buttons[0]!.trigger('click')
    expect(stars(wrapper)).toEqual(['★', '★'])
    await buttons[1]!.trigger('click')
    expect(stars(wrapper)).toEqual(['★', '☆'])
    await flushPromises()

    expect(calls.filter((c) => c.method !== 'GET').map((c) => `${c.method} ${c.path}`)).toEqual([
      'PUT /api/items/2/bookmark',
      'DELETE /api/items/1/bookmark',
    ])
    expect(stars(wrapper)).toEqual(['★', '☆'])
  })

  it('"즐겨찾기만"을 누르면 주소(?bookmarked=true)가 바뀌고 다른 조건과 함께 요청한다. 다시 누르면 빠진다', async () => {
    const { calls } = stubBookmarkServer()
    const { wrapper, router } = await mountApp('/?q=기사')
    expect(filterButton(wrapper).attributes('aria-pressed')).toBe('false')

    await filterButton(wrapper).trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ q: '기사', bookmarked: 'true' })
    expect(filterButton(wrapper).attributes('aria-pressed')).toBe('true')
    expect(titles(wrapper)).toEqual(['기사 1'])

    await filterButton(wrapper).trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ q: '기사' })
    expect(itemRequests(calls)).toEqual([
      { q: '기사' },
      { q: '기사', bookmarked: 'true' },
      { q: '기사' },
    ])
  })

  it('"true"가 아닌 값은 요청 없이 주소에서 지운다 (다른 조건은 그대로)', async () => {
    for (const value of ['false', 'abc']) {
      const { calls } = stubBookmarkServer()
      const { router } = await mountApp(`/?bookmarked=${value}&sourceId=1`)

      expect(router.currentRoute.value.fullPath).toBe('/?sourceId=1')
      expect(itemRequests(calls)).toEqual([{ sourceId: '1' }])
    }
  })

  it('즐겨찾기만 보는 중에 별을 빼도 다시 불러올 때까지 목록에 남는다', async () => {
    stubBookmarkServer()
    const { wrapper } = await mountApp('/?bookmarked=true')
    expect(titles(wrapper)).toEqual(['기사 1'])

    await wrapper.get('article button.bookmark').trigger('click')
    await flushPromises()

    expect(titles(wrapper)).toEqual(['기사 1'])
    expect(stars(wrapper)).toEqual(['☆'])
  })

  it('즐겨찾기한 기사가 없으면 그렇게 알리고, 탭 제목에도 넣는다', async () => {
    stubApi(({ path }) =>
      path.startsWith('/api/sources')
        ? jsonResponse([])
        : jsonResponse({ items: [], nextCursor: null }),
    )
    const { wrapper } = await mountApp('/?bookmarked=true')

    expect(wrapper.text()).toContain('즐겨찾기한 기사가 없습니다.')
    expect(document.title).toBe('즐겨찾기 · 기사 · News Aggregator')
  })

  it('바꾸지 못하면 별을 되돌리고 그 기사에 알린다', async () => {
    stubApi(({ method, path }) => {
      if (path.startsWith('/api/sources')) return jsonResponse([])
      if (method === 'PUT') return problemResponse(404, '기사를 찾을 수 없습니다')
      return jsonResponse({ items: [item(2), item(1)], nextCursor: null })
    })
    const { wrapper } = await mountApp('/')

    await wrapper.findAll('article button.bookmark')[1]!.trigger('click')
    await flushPromises()

    expect(stars(wrapper)).toEqual(['☆', '☆'])
    const alerts = wrapper.findAll('article [role="alert"]')
    expect(alerts.map((a) => a.text())).toEqual([
      '즐겨찾기를 바꾸지 못했습니다. 기사를 찾을 수 없습니다',
    ])
    expect(wrapper.findAll('article')[1]!.find('[role="alert"]').exists()).toBe(true)
  })
})

describe('ItemsView (새 기사 알림)', () => {
  const INTERVAL = 60_000

  /** 기사는 list 순서대로(맨 앞이 최신), size만큼 돌려준다. 테스트가 list 앞에 넣으면 새 기사가 들어온 것 */
  function stubGrowingServer(list: ReturnType<typeof item>[]) {
    return stubServer({
      sources: () => jsonResponse([source(1, '뉴스')]),
      items: (query) =>
        jsonResponse({ items: list.slice(0, Number(query.size ?? 20)), nextCursor: null }),
    })
  }

  const notice = (wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper']) =>
    wrapper.find('.new-items button')
  const announcement = (wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper']) =>
    wrapper.get('.new-items [aria-live="polite"]').text()

  let unmount: (() => void) | null = null

  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] })
    // jsdom은 스크롤을 구현하지 않는다(부르면 "Not implemented" 오류를 찍음)
    vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
  })

  afterEach(() => {
    unmount?.()
    unmount = null
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('새 기사가 들어오면 목록은 그대로 두고 버튼과 안내를 보여 준다', async () => {
    const list = [item(2, { title: '기사 2' }), item(1, { title: '기사 1' })]
    const fetch = stubGrowingServer(list)
    const { wrapper } = await mountApp('/?q=기사')
    expect(announcement(wrapper)).toBe('')

    await vi.advanceTimersByTimeAsync(INTERVAL)
    await flushPromises()
    expect(notice(wrapper).exists()).toBe(false)

    list.unshift(item(3, { title: '기사 3' }))
    await vi.advanceTimersByTimeAsync(INTERVAL)
    await flushPromises()

    expect(notice(wrapper).text()).toBe('새 기사가 있습니다 · 보기')
    expect(announcement(wrapper)).toBe('새 기사가 있습니다.')
    expect(titles(wrapper)).toEqual(['기사 2', '기사 1'])
    // 확인 요청도 같은 검색 조건으로 보낸다
    expect(itemQueries(fetch)).toEqual([{ q: '기사' }, { q: '기사' }, { q: '기사' }])
  })

  it('버튼을 누르면 첫 페이지부터 다시 불러오고, 맨 위로 올리고, 목록 제목으로 포커스를 옮긴다', async () => {
    const list = [item(2, { title: '기사 2' }), item(1, { title: '기사 1' })]
    stubGrowingServer(list)
    const { wrapper } = await mountApp('/', { attachToDocument: true })
    unmount = () => wrapper.unmount()
    list.unshift(item(3, { title: '기사 3' }))
    await vi.advanceTimersByTimeAsync(INTERVAL)
    await flushPromises()

    await notice(wrapper).trigger('click')
    await flushPromises()

    expect(titles(wrapper)).toEqual(['기사 3', '기사 2', '기사 1'])
    expect(notice(wrapper).exists()).toBe(false)
    expect(announcement(wrapper)).toBe('')
    expect(window.scrollTo).toHaveBeenCalledWith({ top: 0 })
    expect(document.activeElement?.textContent).toBe('기사 목록')
  })

  it('조건을 바꾸면 알림을 내리고 새 조건으로 다시 센다', async () => {
    const list = [item(2), item(1)]
    const fetch = stubGrowingServer(list)
    const { wrapper } = await mountApp('/')
    list.unshift(item(3))
    await vi.advanceTimersByTimeAsync(INTERVAL)
    await flushPromises()
    expect(notice(wrapper).exists()).toBe(true)

    await wrapper.get('select').setValue('1')
    await flushPromises()
    expect(notice(wrapper).exists()).toBe(false)
    expect(itemQueries(fetch)).toEqual([{}, {}, { sourceId: '1' }])

    await vi.advanceTimersByTimeAsync(INTERVAL)
    await flushPromises()
    expect(itemQueries(fetch)).toEqual([{}, {}, { sourceId: '1' }, { sourceId: '1' }])
  })

  it('검색어가 한도를 넘어 목록을 요청하지 않을 때는 확인도 하지 않는다', async () => {
    const fetch = stubGrowingServer([item(1)])
    await mountApp(`/?q=${'가'.repeat(101)}`)

    await vi.advanceTimersByTimeAsync(INTERVAL * 3)
    await flushPromises()
    expect(itemQueries(fetch)).toEqual([])
  })

  it('즐겨찾기만 보는 중에는 새 기사를 확인하지 않는다 (새로 수집한 기사는 즐겨찾기가 아니므로)', async () => {
    const fetch = stubGrowingServer([item(1)])
    await mountApp('/?bookmarked=true')

    await vi.advanceTimersByTimeAsync(INTERVAL * 3)
    await flushPromises()
    expect(itemQueries(fetch)).toEqual([{ bookmarked: 'true' }])
  })
})
