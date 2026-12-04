import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { jsonResponse, mountApp, page, source, stubServer } from './support'

afterEach(() => {
  vi.unstubAllGlobals()
})

function stubDefaultServer() {
  return stubServer({
    sources: () => jsonResponse([source(1, '뉴스')]),
    items: () => jsonResponse(page([1])),
  })
}

describe('App (화면 이동)', () => {
  it('지금 화면의 메뉴에 aria-current="page"를 붙인다', async () => {
    stubDefaultServer()
    const { wrapper } = await mountApp('/')

    const current = wrapper.findAll('nav a').filter((a) => a.attributes('aria-current') === 'page')
    expect(current.map((a) => a.text())).toEqual(['기사'])
  })

  it('메뉴로 소스 관리 화면에 갔다가 기사 화면으로 돌아온다', async () => {
    stubDefaultServer()
    const { wrapper, router } = await mountApp('/')

    await wrapper
      .findAll('nav a')
      .find((a) => a.text() === '소스 관리')!
      .trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/sources')
    expect(wrapper.get('h2').text()).toBe('소스 관리')

    await wrapper
      .findAll('nav a')
      .find((a) => a.text() === '기사')!
      .trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/')
    expect(wrapper.find('article').exists()).toBe(true)
  })

  it('없는 주소면 안내와 기사 목록 링크를 보여 준다', async () => {
    stubDefaultServer()
    const { wrapper } = await mountApp('/no-such-page')

    expect(wrapper.text()).toContain('페이지를 찾을 수 없습니다.')
    expect(wrapper.get('main a').attributes('href')).toBe('/')
  })
})
