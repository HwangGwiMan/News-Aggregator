import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  jsonResponse,
  mountApp,
  noContentResponse,
  page,
  problemResponse,
  source,
  stubApi,
  stubServer,
} from './support'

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

describe('App (로그아웃)', () => {
  function stubLoggedInServer(logout: () => Response) {
    return stubApi((call) => {
      if (call.path === '/api/auth/logout') return logout()
      if (call.path.startsWith('/api/sources')) return jsonResponse([source(1, '뉴스')])
      return jsonResponse(page([1]))
    })
  }

  it('로그인한 아이디와 로그아웃 버튼을 보여 준다', async () => {
    stubLoggedInServer(() => noContentResponse())
    const { wrapper } = await mountApp('/', { loggedInAs: 'dev' })

    expect(wrapper.get('.username').text()).toBe('dev')
    expect(wrapper.get('.account button').text()).toBe('로그아웃')
  })

  it('로그아웃하면 CSRF 헤더와 함께 요청하고 로그인 화면으로 간다', async () => {
    document.cookie = 'XSRF-TOKEN=token-1; path=/'
    const calls = stubLoggedInServer(() => noContentResponse())
    const { wrapper, router } = await mountApp('/', { loggedInAs: 'dev' })

    await wrapper.get('.account button').trigger('click')
    await flushPromises()
    document.cookie = 'XSRF-TOKEN=; path=/; expires=Thu, 01 Jan 1970 00:00:00 GMT'

    expect(calls.filter((c) => c.path === '/api/auth/logout')).toMatchObject([{ method: 'POST' }])
    // 헤더는 stubApi가 갈아 끼운 fetch에 넘어간 인자에서 본다
    const [, init] = vi
      .mocked(globalThis.fetch)
      .mock.calls.find(([input]) => String(input) === '/api/auth/logout')!
    expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('token-1')
    expect(router.currentRoute.value.fullPath).toBe('/login')
    expect(wrapper.find('nav').exists()).toBe(false)
  })

  it('로그아웃에 실패하면 화면을 그대로 두고 알린다', async () => {
    stubLoggedInServer(() => problemResponse(500, '서버 오류'))
    const { wrapper, router } = await mountApp('/sources', { loggedInAs: 'dev' })

    await wrapper.get('.account button').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/sources')
    expect(wrapper.get('.logout-error').text()).toBe('로그아웃하지 못했습니다. 서버 오류')
    expect(wrapper.get('.username').text()).toBe('dev')
  })
})
