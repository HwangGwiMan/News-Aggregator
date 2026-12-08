import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, type VueWrapper } from '@vue/test-utils'
import {
  controllableFetch,
  jsonResponse,
  mountApp,
  noContentResponse,
  page,
  problemResponse,
  source,
  stubApi,
  type ApiCall,
} from '@/__tests__/support'

let mounted: VueWrapper | null = null

afterEach(() => {
  mounted?.unmount()
  mounted = null
  vi.unstubAllGlobals()
})

/** 로그인 안 한 상태로 시작하는 가짜 서버. 로그인(dev / pw)에 성공하면 로그인 상태가 된다 */
function fakeServer(options: { login?: (call: ApiCall) => Response } = {}) {
  let loggedIn = false
  const calls = stubApi((call) => {
    if (call.path === '/api/auth/me') {
      return loggedIn
        ? jsonResponse({ username: 'dev' })
        : problemResponse(401, '로그인이 필요합니다')
    }
    if (call.path === '/api/auth/login') {
      const response = options.login?.(call) ?? noContentResponse()
      loggedIn = response.status === 204
      return response
    }
    if (!loggedIn) return problemResponse(401, '로그인이 필요합니다')
    if (call.path.startsWith('/api/sources')) return jsonResponse([source(1, '뉴스')])
    if (call.path.startsWith('/api/items')) return jsonResponse(page([1]))
    throw new Error(`예상하지 못한 요청: ${call.method} ${call.path}`)
  })
  return calls
}

async function open(path: string) {
  const result = await mountApp(path, { loggedInAs: null, attachToDocument: true })
  mounted = result.wrapper
  return result
}

async function fillAndSubmit(wrapper: VueWrapper, username: string, password: string) {
  await wrapper.get('#login-username').setValue(username)
  await wrapper.get('#login-password').setValue(password)
  await wrapper.get('form').trigger('submit')
  await flushPromises()
}

describe('로그인 확인과 이동', () => {
  it('로그인 안 했으면 로그인 화면으로 보내고, 돌아올 주소를 남긴다', async () => {
    const calls = fakeServer()

    const { wrapper, router } = await open('/sources?x=1')

    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query).toEqual({ redirect: '/sources?x=1' })
    expect(wrapper.get('h2').text()).toBe('로그인')
    // 소스 목록은 요청하지 않는다
    expect(calls.map((c) => c.path)).toEqual(['/api/auth/me'])
  })

  it('로그인 화면에서는 메뉴를 숨기고, 아이디 칸에 포커스를 둔다', async () => {
    fakeServer()

    const { wrapper } = await open('/')

    expect(wrapper.find('nav').exists()).toBe(false)
    expect(document.activeElement).toBe(wrapper.get('#login-username').element)
  })

  it('첫 화면이면 redirect를 붙이지 않는다', async () => {
    fakeServer()

    const { router } = await open('/')

    expect(router.currentRoute.value.fullPath).toBe('/login')
  })

  it('로그인하면 원래 화면으로 돌아가고 아이디와 로그아웃 버튼을 보여 준다', async () => {
    const calls = fakeServer()
    const { wrapper, router } = await open('/sources')

    await fillAndSubmit(wrapper, 'DEV', 'pw')

    expect(calls.find((c) => c.path === '/api/auth/login')).toMatchObject({
      method: 'POST',
      body: { username: 'DEV', password: 'pw' },
    })
    expect(router.currentRoute.value.fullPath).toBe('/sources')
    expect(wrapper.get('h2').text()).toBe('소스 관리')
    // 상단의 아이디는 서버가 아는 이름(설정에 적은 그대로)
    expect(wrapper.get('.username').text()).toBe('dev')
    expect(wrapper.get('.account button').text()).toBe('로그아웃')
  })

  it('다른 사이트를 가리키는 redirect는 무시하고 기사 목록으로 간다', async () => {
    fakeServer()
    const { wrapper, router } = await open('/login?redirect=//evil.example.com')

    await fillAndSubmit(wrapper, 'dev', 'pw')

    expect(router.currentRoute.value.fullPath).toBe('/')
  })

  it('이미 로그인했는데 로그인 화면으로 오면 돌아갈 곳으로 보낸다', async () => {
    stubApi(() => jsonResponse([source(1, '뉴스')]))
    const { router } = await mountApp('/login?redirect=/sources')

    expect(router.currentRoute.value.fullPath).toBe('/sources')
  })

  it('로그인 확인이 401이 아닌 이유로 실패하면 화면을 열고 그 화면의 오류를 보여 준다', async () => {
    stubApi(() => new Response('', { status: 502 }))

    const { wrapper, router } = await open('/sources')

    expect(router.currentRoute.value.fullPath).toBe('/sources')
    expect(wrapper.text()).toContain('서버에 연결할 수 없습니다')
  })

  it('쓰는 중에 API가 401을 주면(세션이 끝남) 지금 주소를 남기고 로그인 화면으로', async () => {
    let expired = false
    stubApi((call) => {
      if (expired) return problemResponse(401, '로그인이 필요합니다')
      if (call.path.startsWith('/api/sources')) return jsonResponse([source(1, '뉴스')])
      return jsonResponse(page([1]))
    })
    const { wrapper, router } = await mountApp('/sources')
    mounted = wrapper

    expired = true
    await wrapper
      .findAll('button')
      .find((b) => b.text() === '새로 고침')!
      .trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query).toEqual({ redirect: '/sources' })
    expect(wrapper.find('nav').exists()).toBe(false)
  })
})

describe('로그인 실패', () => {
  it('아이디·비밀번호가 틀리면 알리고, 비밀번호 칸을 비워 그리로 포커스를 옮긴다', async () => {
    fakeServer({ login: () => problemResponse(401, '아이디 또는 비밀번호가 맞지 않습니다') })
    const { wrapper, router } = await open('/')

    await fillAndSubmit(wrapper, 'dev', 'wrong')

    expect(router.currentRoute.value.name).toBe('login')
    expect(wrapper.get('[role="alert"]').text()).toBe('아이디 또는 비밀번호가 맞지 않습니다')
    const password = wrapper.get<HTMLInputElement>('#login-password')
    expect(password.element.value).toBe('')
    expect(document.activeElement).toBe(password.element)
    expect(wrapper.get<HTMLInputElement>('#login-username').element.value).toBe('dev')
  })

  it('시도가 너무 많으면(429) Retry-After로 기다릴 시간을 알린다', async () => {
    fakeServer({
      login: () => {
        const response = problemResponse(
          429,
          '로그인 시도가 너무 많습니다. 15분 뒤에 다시 시도하세요',
        )
        response.headers.set('Retry-After', '125')
        return response
      },
    })
    const { wrapper } = await open('/')

    await fillAndSubmit(wrapper, 'dev', 'pw')

    expect(wrapper.get('[role="alert"]').text()).toBe(
      '로그인 시도가 너무 많습니다. 약 3분 뒤에 다시 시도하세요.',
    )
  })

  it('400이면 칸 아래에 알리고 첫 번째 틀린 칸으로 포커스를 옮긴다', async () => {
    fakeServer({
      login: () =>
        problemResponse(400, '입력값이 올바르지 않습니다', {
          errors: [{ field: 'password', message: '비밀번호를 입력하세요' }],
        }),
    })
    const { wrapper } = await open('/')

    await fillAndSubmit(wrapper, 'dev', ' ')

    const password = wrapper.get('#login-password')
    expect(wrapper.get('#login-password-error').text()).toBe('비밀번호를 입력하세요')
    expect(password.attributes('aria-invalid')).toBe('true')
    expect(password.attributes('aria-describedby')).toBe('login-password-error')
    expect(document.activeElement).toBe(password.element)
  })

  it('서버에 닿지 못하면 연결할 수 없다고 알린다', async () => {
    fakeServer({ login: () => new Response('', { status: 502 }) })
    const { wrapper } = await open('/')

    await fillAndSubmit(wrapper, 'dev', 'pw')

    expect(wrapper.get('[role="alert"]').text()).toContain('서버에 연결할 수 없습니다')
  })
})

describe('보내는 중', () => {
  it('응답을 기다리는 동안 버튼을 막고 "로그인 중…"으로 보여 준다', async () => {
    const { fetch, requests } = controllableFetch()
    vi.stubGlobal('fetch', fetch)
    const pending = open('/')
    // 라우터가 화면을 옮기기 전 확인(GET /api/auth/me)을 보낼 때까지
    await flushPromises()
    requests[0]!.respond(problemResponse(401, '로그인이 필요합니다'))
    const { wrapper } = await pending

    await wrapper.get('#login-username').setValue('dev')
    await wrapper.get('#login-password').setValue('pw')
    await wrapper.get('form').trigger('submit')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    const button = wrapper.get('button[type="submit"]')
    expect(button.text()).toBe('로그인 중…')
    expect(button.attributes('disabled')).toBeDefined()
    // 두 번 눌러도 요청은 한 번
    expect(requests.filter((r) => r.url === '/api/auth/login')).toHaveLength(1)

    requests[1]!.respond(problemResponse(401, '아이디 또는 비밀번호가 맞지 않습니다'))
    await flushPromises()
    expect(wrapper.get('button[type="submit"]').text()).toBe('로그인')
  })
})
