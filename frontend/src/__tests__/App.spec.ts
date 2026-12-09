import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { setAuthenticated } from '@/composables/auth'
import { setFlash } from '@/composables/flash'
import { createAppRouter } from '@/router'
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

    expect(wrapper.get('h2').text()).toBe('페이지를 찾을 수 없습니다')
    expect(wrapper.get('main a').attributes('href')).toBe('/')
  })
})

describe('App (탭 제목)', () => {
  it('화면마다 탭 제목을 바꾸고, 기사 목록은 주소의 검색어·라벨을 넣는다', async () => {
    stubApi((call) => {
      if (call.path === '/api/sources/1') return jsonResponse(source(1, '뉴스'))
      if (call.path === '/api/sources') return jsonResponse([source(1, '뉴스')])
      return jsonResponse(page([1]))
    })
    const { router } = await mountApp('/')
    expect(document.title).toBe('기사 · News Aggregator')

    await router.push('/?q=경제&label=AI')
    expect(document.title).toBe("'경제' 검색 · 'AI' 라벨 · 기사 · News Aggregator")
    // 소스만 바꿔도 검색어 제목은 그대로 (라우트 하나에서 제목을 계산한다)
    await router.push('/?q=경제&label=AI&sourceId=1')
    expect(document.title).toBe("'경제' 검색 · 'AI' 라벨 · 기사 · News Aggregator")

    const titles: Record<string, string> = {
      '/sources': '소스 관리',
      '/sources/new': '소스 추가',
      '/sources/1/edit': '소스 수정',
      '/no-such-page': '페이지를 찾을 수 없음',
    }
    const seen: Record<string, string> = {}
    for (const path of Object.keys(titles)) {
      await router.push(path)
      seen[path] = document.title.replace(' · News Aggregator', '')
    }
    expect(seen).toEqual(titles)
  })

  it('로그인 화면의 제목', async () => {
    stubApi(() => problemResponse(401, '로그인이 필요합니다'))
    await mountApp('/sources', { loggedInAs: null })
    expect(document.title).toBe('로그인 · News Aggregator')
  })
})

describe('App (화면 이동 시 포커스)', () => {
  let mounted: VueWrapper | null = null
  afterEach(() => {
    mounted?.unmount()
    mounted = null
  })

  async function mountAttached(path: string, options: { loggedInAs?: string | null } = {}) {
    const result = await mountApp(path, { ...options, attachToDocument: true })
    mounted = result.wrapper
    return result
  }

  async function clickMenu(wrapper: VueWrapper, name: string) {
    const link = wrapper.findAll('nav a').find((a) => a.text() === name)!
    ;(link.element as HTMLElement).focus()
    await link.trigger('click')
    await flushPromises()
  }

  it('메뉴로 다른 화면에 가면 새 화면의 제목으로 포커스를 옮긴다', async () => {
    stubDefaultServer()
    const { wrapper } = await mountAttached('/')

    await clickMenu(wrapper, '소스 관리')
    expect(document.activeElement?.tagName).toBe('H2')
    expect(document.activeElement?.textContent).toBe('소스 관리')

    // 기사 목록의 제목은 보이지 않지만 포커스는 받는다
    await clickMenu(wrapper, '기사')
    expect(document.activeElement?.textContent).toBe('기사 목록')
  })

  it('첫 화면에서는 포커스를 옮기지 않는다', async () => {
    stubDefaultServer()
    await mountAttached('/sources')
    expect(document.activeElement).toBe(document.body)
  })

  it('앱을 그린 뒤 끝나는 첫 이동(main.ts의 순서)도 첫 화면으로 본다', async () => {
    // mountApp은 주소로 옮긴 뒤 그리지만, 실제 앱은 그린 뒤 첫 이동(START_LOCATION → 주소)이 끝난다
    stubDefaultServer()
    setAuthenticated('tester')
    const router = createAppRouter(createMemoryHistory())
    mounted = mount(App, { global: { plugins: [router] }, attachTo: document.body })
    await router.push('/sources')
    await flushPromises()

    expect(mounted.get('h2').text()).toBe('소스 관리')
    expect(document.activeElement).toBe(document.body)
  })

  it('쿼리만 바뀌면(검색, 필터) 포커스를 옮기지 않는다', async () => {
    stubDefaultServer()
    const { wrapper, router } = await mountAttached('/')
    const search = wrapper.get('input[type="search"]').element as HTMLInputElement
    search.focus()

    await router.push('/?q=경제')
    await flushPromises()

    expect(document.activeElement).toBe(search)

    // 포커스가 본문 밖(상단 메뉴)에 있어도 같은 화면이면 옮기지 않는다: 검색 중에 메뉴 "기사"를 누르면 조건만 풀린다
    await clickMenu(wrapper, '기사')
    expect(router.currentRoute.value.fullPath).toBe('/')
    expect(document.activeElement?.textContent).toBe('기사')
  })

  it('새 화면이 스스로 포커스를 옮기면(저장 안내) 그대로 둔다', async () => {
    stubDefaultServer()
    const { wrapper } = await mountAttached('/')
    setFlash("'경향' 소스를 등록했습니다.")

    await clickMenu(wrapper, '소스 관리')

    expect(document.activeElement?.textContent).toBe("'경향' 소스를 등록했습니다.")
  })

  it('로그아웃해 로그인 화면으로 가면 아이디 칸이 포커스를 받는다', async () => {
    stubApi((call) => {
      if (call.path === '/api/auth/logout') return noContentResponse()
      if (call.path === '/api/sources') return jsonResponse([source(1, '뉴스')])
      return jsonResponse(page([1]))
    })
    const { wrapper } = await mountAttached('/', { loggedInAs: 'dev' })
    const logout = wrapper.get('.account button')
    ;(logout.element as HTMLElement).focus()

    await logout.trigger('click')
    await flushPromises()

    expect(document.activeElement).toBe(wrapper.get('#login-username').element)
  })

  it('"본문으로 건너뛰기"는 주소를 바꾸지 않고 본문으로 포커스를 옮긴다', async () => {
    stubDefaultServer()
    const { wrapper, router } = await mountAttached('/sources')
    const skip = wrapper.get('a.skip-link')
    expect(skip.text()).toBe('본문으로 건너뛰기')

    await skip.trigger('click')

    expect(document.activeElement).toBe(wrapper.get('main').element)
    expect(router.currentRoute.value.fullPath).toBe('/sources')
  })

  it('로그인 화면에는 메뉴가 없어 "본문으로 건너뛰기"도 없다', async () => {
    stubApi(() => problemResponse(401, '로그인이 필요합니다'))
    const { wrapper } = await mountAttached('/login', { loggedInAs: null })
    expect(wrapper.find('a.skip-link').exists()).toBe(false)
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
