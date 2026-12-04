import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import App from '../App.vue'
import { item, jsonResponse, problemResponse, queryOf, source } from './support'

afterEach(() => {
  vi.unstubAllGlobals()
})

/** 경로별로 응답하는 가짜 서버 */
function stubServer(handlers: {
  sources: () => Response
  items: (query: Record<string, string>) => Response
}) {
  const fetch = vi.fn<typeof globalThis.fetch>(async (input) => {
    const url = String(input)
    if (url.startsWith('/api/sources')) return handlers.sources()
    if (url.startsWith('/api/items')) return handlers.items(queryOf(url))
    throw new Error(`예상하지 못한 요청: ${url}`)
  })
  vi.stubGlobal('fetch', fetch)
  return fetch
}

describe('App', () => {
  it('소스 목록과 기사 목록을 불러오고, 소스를 고르면 그 소스의 기사만 다시 불러온다', async () => {
    const fetch = stubServer({
      sources: () => jsonResponse([source(1, '뉴스'), source(2, '블로그')]),
      items: (query) =>
        query.sourceId === '2'
          ? jsonResponse({
              items: [item(20, { title: '블로그 글', source: { id: 2, name: '블로그' } })],
              nextCursor: null,
            })
          : jsonResponse({ items: [item(10, { title: '뉴스 기사' })], nextCursor: null }),
    })
    const wrapper = mount(App)
    await flushPromises()

    expect(wrapper.findAll('option').map((o) => o.text())).toEqual(['전체', '뉴스', '블로그'])
    expect(wrapper.get('h2').text()).toBe('뉴스 기사')

    await wrapper.get('select').setValue(2)
    await flushPromises()

    expect(queryOf(String(fetch.mock.lastCall![0]))).toMatchObject({ sourceId: '2' })
    expect(wrapper.findAll('h2').map((h) => h.text())).toEqual(['블로그 글'])
  })

  it('소스 목록을 불러오지 못해도 기사 목록은 보여 준다', async () => {
    stubServer({
      sources: () => problemResponse(500, '서버 오류'),
      items: () => jsonResponse({ items: [item(10)], nextCursor: null }),
    })
    const wrapper = mount(App)
    await flushPromises()

    expect(wrapper.text()).toContain('소스 목록을 불러오지 못했습니다.')
    expect(wrapper.findAll('h2')).toHaveLength(1)
  })
})
