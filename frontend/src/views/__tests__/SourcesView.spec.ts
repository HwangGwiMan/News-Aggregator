import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { jsonResponse, mountApp, problemResponse, source, stubServer } from '@/__tests__/support'

afterEach(() => {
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
})
