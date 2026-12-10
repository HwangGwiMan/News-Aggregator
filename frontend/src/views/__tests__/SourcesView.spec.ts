import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  controllableFetch,
  jsonResponse,
  mountApp,
  problemResponse,
  source,
  stubApi,
  stubServer,
} from '@/__tests__/support'
import * as download from '@/utils/download'

// "다음 수집"이 현재 시각과 비교하므로 Date만 고정한다 (source()의 기본 다음 수집은 02:00).
beforeEach(() => {
  vi.useFakeTimers({ now: new Date('2026-12-04T01:30:00Z'), toFake: ['Date'] })
})
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

const names = (wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper']) =>
  wrapper.findAll('article h3').map((h) => h.text())

describe('SourcesView', () => {
  it('소스를 이름순으로 보여 주고, 이름을 누르면 그 소스의 기사 목록으로 간다', async () => {
    stubServer({
      sources: () => jsonResponse([source(1, '한겨레'), source(2, '경향')]),
      items: () => jsonResponse({ items: [], nextCursor: null }),
    })
    const { wrapper, router } = await mountApp('/sources')

    expect(names(wrapper)).toEqual(['경향', '한겨레'])

    await wrapper.get('article h3 a').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/?sourceId=2')
  })

  it('새로 고침을 누르면 목록을 다시 받아 온다', async () => {
    let call = 0
    const fetch = stubServer({
      sources: () =>
        jsonResponse(
          ++call === 1 ? [source(1, '뉴스')] : [source(1, '뉴스'), source(2, '새 소스')],
        ),
    })
    const { wrapper } = await mountApp('/sources')
    expect(names(wrapper)).toEqual(['뉴스'])

    await wrapper
      .findAll('button')
      .find((b) => b.text() === '새로 고침')!
      .trigger('click')
    await flushPromises()

    expect(fetch).toHaveBeenCalledTimes(2)
    expect(names(wrapper)).toEqual(['뉴스', '새 소스'])
  })

  it('소스가 없으면 안내를 보여 준다', async () => {
    stubServer({ sources: () => jsonResponse([]) })
    const { wrapper } = await mountApp('/sources')

    expect(wrapper.text()).toContain('등록된 소스가 없습니다.')
  })

  it('불러오지 못하면 오류와 다시 시도 버튼을 보여 준다', async () => {
    let fail = true
    stubServer({
      sources: () => (fail ? problemResponse(500, '서버 오류') : jsonResponse([source(1, '뉴스')])),
    })
    const { wrapper } = await mountApp('/sources')
    expect(wrapper.get('[role="alert"]').text()).toContain('서버 오류')

    fail = false
    await wrapper.get('[role="alert"] button').trigger('click')
    await flushPromises()

    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
    expect(names(wrapper)).toEqual(['뉴스'])
  })

  describe('켜기/끄기, 지금 수집', () => {
    type Wrapper = Awaited<ReturnType<typeof mountApp>>['wrapper']
    const button = (wrapper: Wrapper, label: string) =>
      wrapper.findAll('button').find((b) => b.attributes('aria-label') === label)!
    const card = (wrapper: Wrapper, name: string) =>
      wrapper.findAll('article').find((a) => a.get('h3').text() === name)!
    const refreshButton = (wrapper: Wrapper) => wrapper.get('.toolbar button.refresh')

    /** 응답 시점을 테스트가 정하는 서버로 소스 관리 화면을 띄운다. 첫 목록은 바로 응답한다 */
    async function setup() {
      const { fetch, requests } = controllableFetch()
      vi.stubGlobal('fetch', fetch)
      const mounted = mountApp('/sources')
      await flushPromises()
      requests[0]!.respond(jsonResponse([source(1, '경향'), source(2, '한겨레')]))
      const { wrapper } = await mounted
      await flushPromises()
      return { wrapper, requests }
    }

    it('끄기: 처리 중에는 그 행과 새로 고침을 막고, 응답으로 행을 바꾼다', async () => {
      const { wrapper, requests } = await setup()

      await button(wrapper, '경향 끄기').trigger('click')

      expect(requests[1]).toMatchObject({
        url: '/api/sources/1',
        method: 'PATCH',
        body: { enabled: false },
      })
      expect(button(wrapper, '경향 처리 중…').attributes('disabled')).toBeDefined()
      expect(button(wrapper, '경향 지금 수집').attributes('disabled')).toBeDefined()
      expect(refreshButton(wrapper).attributes('disabled')).toBeDefined()
      // 다른 소스는 계속 조작할 수 있다.
      expect(button(wrapper, '한겨레 끄기').attributes('disabled')).toBeUndefined()

      requests[1]!.respond(jsonResponse(source(1, '경향', false)))
      await flushPromises()

      const row = card(wrapper, '경향')
      expect(row.get('.status').text()).toBe('꺼짐')
      expect(row.get('.result').text()).toBe('수집을 껐습니다.')
      expect(button(wrapper, '경향 켜기').attributes('disabled')).toBeUndefined()
      expect(button(wrapper, '경향 지금 수집').attributes('disabled')).toBeDefined()
      expect(refreshButton(wrapper).attributes('disabled')).toBeUndefined()
    })

    it('지금 수집: 202 응답이면 "1분 안에 수집됩니다"와 "곧 수집"을 보여 준다', async () => {
      const { wrapper, requests } = await setup()

      await button(wrapper, '한겨레 지금 수집').trigger('click')
      expect(button(wrapper, '한겨레 요청 중…').exists()).toBe(true)
      expect(requests[1]).toMatchObject({ url: '/api/sources/2/fetch-now', method: 'POST' })

      requests[1]!.respond(
        jsonResponse(source(2, '한겨레', true, { nextFetchAt: '2026-12-04T01:30:00Z' }), 202),
      )
      await flushPromises()

      const row = card(wrapper, '한겨레')
      expect(row.get('.result').text()).toBe('1분 안에 수집됩니다. 결과를 자동으로 확인합니다.')
      expect(row.text()).toContain('곧 수집 (1분 안)')
    })

    it('실패하면 그 행에만 오류를 보여 주고 행은 그대로 둔다', async () => {
      const { wrapper, requests } = await setup()

      await button(wrapper, '경향 끄기').trigger('click')
      requests[1]!.fail(new TypeError('Failed to fetch'))
      await flushPromises()

      const row = card(wrapper, '경향')
      expect(row.get('[role="alert"]').text()).toBe('서버에 연결할 수 없습니다.')
      expect(row.get('.status').text()).toBe('수집 대기')
      expect(button(wrapper, '경향 끄기').attributes('disabled')).toBeUndefined()
      expect(card(wrapper, '한겨레').find('[role="alert"]').exists()).toBe(false)
    })

    it('새로 고침하면 안내를 지우고, 받는 동안에는 버튼을 막는다', async () => {
      const { wrapper, requests } = await setup()
      await button(wrapper, '경향 지금 수집').trigger('click')
      requests[1]!.respond(jsonResponse(source(1, '경향'), 202))
      await flushPromises()
      expect(card(wrapper, '경향').get('.result').text()).toBe(
        '1분 안에 수집됩니다. 결과를 자동으로 확인합니다.',
      )

      await refreshButton(wrapper).trigger('click')

      expect(card(wrapper, '경향').get('.result').text()).toBe('')
      expect(button(wrapper, '경향 끄기').attributes('disabled')).toBeDefined()

      requests[2]!.respond(jsonResponse([source(1, '경향'), source(2, '한겨레')]))
      await flushPromises()
      expect(button(wrapper, '경향 끄기').attributes('disabled')).toBeUndefined()
    })
  })

  describe('수집 결과 자동 확인', () => {
    type Wrapper = Awaited<ReturnType<typeof mountApp>>['wrapper']
    const NOW = '2026-12-04T01:30:00Z'
    const button = (wrapper: Wrapper, label: string) =>
      wrapper.findAll('button').find((b) => b.attributes('aria-label') === label)!
    const card = (wrapper: Wrapper, name: string) =>
      wrapper.findAll('article').find((a) => a.get('h3').text() === name)!
    const refreshButton = (wrapper: Wrapper) => wrapper.get('.toolbar button.refresh')
    const sourcesRequests = (requests: { url: string; method: string }[]) =>
      requests.filter((r) => r.url === '/api/sources' && r.method === 'GET')

    beforeEach(() => {
      vi.useFakeTimers({ now: new Date(NOW), toFake: ['setTimeout', 'clearTimeout', 'Date'] })
    })

    async function setup(list = [source(1, '경향'), source(2, '한겨레')]) {
      const { fetch, requests } = controllableFetch()
      vi.stubGlobal('fetch', fetch)
      const mounted = mountApp('/sources')
      await flushPromises()
      requests[0]!.respond(jsonResponse(list))
      const { wrapper } = await mounted
      await flushPromises()
      return { wrapper, requests }
    }

    async function respond(request: { respond: (r: Response) => void } | undefined, body: unknown) {
      request!.respond(jsonResponse(body))
      await flushPromises()
    }

    it('지금 수집 뒤 결과가 기록될 때까지 목록을 다시 받고, 결과를 그 행에 알린다', async () => {
      const { wrapper, requests } = await setup()
      await button(wrapper, '한겨레 지금 수집').trigger('click')
      await respond(requests[1], source(2, '한겨레', true, { nextFetchAt: NOW }))

      await vi.advanceTimersByTimeAsync(15_000)
      expect(sourcesRequests(requests)).toHaveLength(2)
      // 조용히 받는 중에는 버튼을 막지 않는다
      expect(button(wrapper, '경향 끄기').attributes('disabled')).toBeUndefined()
      expect(refreshButton(wrapper).text()).toBe('새로 고침')

      // 수집기가 가져갔지만 결과는 아직
      await respond(requests[2], [
        source(1, '경향'),
        source(2, '한겨레', true, { nextFetchAt: '2026-12-04T02:00:00Z' }),
      ])
      expect(card(wrapper, '한겨레').get('.result').text()).toBe(
        '1분 안에 수집됩니다. 결과를 자동으로 확인합니다.',
      )

      await vi.advanceTimersByTimeAsync(15_000)
      await respond(requests[3], [
        source(1, '경향'),
        source(2, '한겨레', true, {
          nextFetchAt: '2026-12-04T02:00:00Z',
          lastFetchedAt: '2026-12-04T01:30:40Z',
        }),
      ])
      const row = card(wrapper, '한겨레')
      expect(row.get('.status').text()).toBe('정상')
      expect(row.get('.result').text()).toBe('수집했습니다.')

      await vi.advanceTimersByTimeAsync(15_000 * 4)
      expect(sourcesRequests(requests)).toHaveLength(3)
    })

    it('수집이 실패로 기록되면 실패를 알리고 오류를 보여 준다', async () => {
      const { wrapper, requests } = await setup([source(1, '경향', true, { nextFetchAt: NOW })])
      await vi.advanceTimersByTimeAsync(15_000)
      await respond(requests[1], [
        source(1, '경향', true, {
          nextFetchAt: '2026-12-04T02:00:00Z',
          lastFetchedAt: '2026-12-04T01:30:10Z',
          consecutiveFailures: 1,
          lastError: '가져오기 실패 [https://source1.example.com/rss]: HTTP 404',
        }),
      ])
      const row = card(wrapper, '경향')
      expect(row.get('.result').text()).toBe('수집하지 못했습니다.')
      expect(row.text()).toContain('HTTP 404')
    })

    it('확인 중에 행 버튼을 누르면 그 확인을 버리고, 버튼 응답으로 바꾼 행을 덮지 않는다', async () => {
      const { wrapper, requests } = await setup([
        source(1, '경향', true, { nextFetchAt: NOW }),
        source(2, '한겨레'),
      ])
      await vi.advanceTimersByTimeAsync(15_000)
      const check = requests[1]!

      await button(wrapper, '한겨레 끄기').trigger('click')
      await flushPromises()
      expect(check.signal?.aborted).toBe(true)
      await respond(requests[2], source(2, '한겨레', false))
      expect(card(wrapper, '한겨레').get('.status').text()).toBe('꺼짐')

      // 버튼 처리가 끝나면 한 주기 뒤 다시 확인한다
      await vi.advanceTimersByTimeAsync(15_000)
      expect(sourcesRequests(requests)).toHaveLength(3)
    })

    it('새로 고치는 동안에는 확인하지 않는다', async () => {
      const { wrapper, requests } = await setup([source(1, '경향', true, { nextFetchAt: NOW })])
      await refreshButton(wrapper).trigger('click')
      await vi.advanceTimersByTimeAsync(15_000 * 3)
      expect(sourcesRequests(requests)).toHaveLength(2)

      await respond(requests[1], [source(1, '경향', true, { nextFetchAt: NOW })])
      await vi.advanceTimersByTimeAsync(15_000)
      expect(sourcesRequests(requests)).toHaveLength(3)
    })

    /** 결과가 오지 않는 채로 5분 한도를 넘겨 확인이 멈춘 상태로 만든다 */
    async function stuckPastLimit() {
      const stuck = source(1, '경향', true, { nextFetchAt: '2026-12-04T02:00:00Z' })
      const { wrapper, requests } = await setup([source(1, '경향', true, { nextFetchAt: NOW })])
      for (let i = 0; i < 20; i++) {
        await vi.advanceTimersByTimeAsync(15_000)
        const last = requests[requests.length - 1]!
        if (last.url === '/api/sources' && !last.signal?.aborted) await respond(last, [stuck])
      }
      const count = sourcesRequests(requests).length
      await vi.advanceTimersByTimeAsync(15_000 * 3)
      expect(sourcesRequests(requests)).toHaveLength(count)
      return { wrapper, requests, count }
    }

    it('5분이 지나 멈춘 소스도 "지금 수집"을 누르면 다시 확인한다', async () => {
      const { wrapper, requests, count } = await stuckPastLimit()
      await button(wrapper, '경향 지금 수집').trigger('click')
      await respond(requests[requests.length - 1], source(1, '경향', true, { nextFetchAt: NOW }))

      await vi.advanceTimersByTimeAsync(15_000)
      expect(sourcesRequests(requests)).toHaveLength(count + 1)
    })

    it('5분이 지나 멈춘 소스도 새로 고침하면 다시 확인한다', async () => {
      const { wrapper, requests, count } = await stuckPastLimit()
      await refreshButton(wrapper).trigger('click')
      await respond(requests[requests.length - 1], [source(1, '경향', true, { nextFetchAt: NOW })])

      await vi.advanceTimersByTimeAsync(15_000)
      expect(sourcesRequests(requests)).toHaveLength(count + 2)
    })
  })

  describe('OPML 내보내기', () => {
    const exportButton = (wrapper: Awaited<ReturnType<typeof mountApp>>['wrapper']) =>
      wrapper.findAll('.toolbar button').find((b) => b.text().includes('내보내'))!

    function opmlFile() {
      return new Response('<opml version="2.0"/>', {
        headers: {
          'Content-Type': 'text/x-opml; charset=UTF-8',
          'Content-Disposition': 'attachment; filename="news-aggregator-20261204.opml"',
        },
      })
    }

    it('받은 파일을 서버가 알려 준 이름으로 내려받게 하고, 빠진 HTML 소스 수를 알린다', async () => {
      const saved: string[] = []
      vi.spyOn(download, 'saveBlob').mockImplementation((_blob, name) => saved.push(name))
      const { fetch, requests } = controllableFetch()
      vi.stubGlobal('fetch', fetch)
      const mounting = mountApp('/sources')
      await flushPromises()
      requests[0]!.respond(
        jsonResponse([
          source(1, '경향'),
          source(2, '블로그', true, { type: 'HTML' }),
          source(3, '사이트', false, { type: 'HTML' }),
        ]),
      )
      const { wrapper } = await mounting
      const status = wrapper.get('.export-status')
      expect(status.attributes('aria-live')).toBe('polite')
      expect(status.text()).toBe('')

      await exportButton(wrapper).trigger('click')
      expect(exportButton(wrapper).text()).toBe('내보내는 중…')
      expect(exportButton(wrapper).attributes('disabled')).toBeDefined()
      expect(status.text()).toBe('OPML 파일을 받는 중…')
      const exports = requests.filter((r) => r.url === '/api/sources/opml')
      expect(exports.map((r) => r.method)).toEqual(['GET'])
      exports[0]!.respond(opmlFile())
      await flushPromises()

      expect(saved).toEqual(['news-aggregator-20261204.opml'])
      expect(exportButton(wrapper).text()).toBe('OPML 내보내기')
      expect(wrapper.get('.export-status').text()).toBe(
        "'news-aggregator-20261204.opml' 파일을 내려받았습니다. RSS 소스만 들어 있습니다(꺼진 소스 포함). HTML 소스 2개는 OPML로 나타낼 수 없어 빠졌습니다.",
      )
      vi.restoreAllMocks()
    })

    it('실패하면 내려받지 않고 알린다', async () => {
      const save = vi.spyOn(download, 'saveBlob').mockImplementation(() => {})
      stubApi(({ path }) =>
        path === '/api/sources/opml'
          ? problemResponse(500, '서버 오류가 발생했습니다')
          : jsonResponse([source(1, '경향')]),
      )
      const { wrapper } = await mountApp('/sources')

      await exportButton(wrapper).trigger('click')
      await flushPromises()

      expect(save).not.toHaveBeenCalled()
      expect(wrapper.get('.export-error').attributes('role')).toBe('alert')
      expect(wrapper.get('.export-error').text()).toBe(
        'OPML 파일을 내보내지 못했습니다. 서버 오류가 발생했습니다',
      )
      expect(wrapper.get('.export-status').text()).toBe('')
      vi.restoreAllMocks()
    })
  })
})
