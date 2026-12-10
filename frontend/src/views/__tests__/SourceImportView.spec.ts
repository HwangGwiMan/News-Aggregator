import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import type { OpmlFeed, OpmlImportResponse } from '@/api/types'
import {
  controllableFetch,
  jsonResponse,
  mountApp,
  problemResponse,
  source,
  stubApi,
} from '@/__tests__/support'
import { MAX_OPML_BYTES } from '@/utils/opml'

afterEach(() => {
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

type Wrapper = Awaited<ReturnType<typeof mountApp>>['wrapper']

const IMPORT = '/api/sources/opml-import'

function feed(n: number, overrides: Partial<OpmlFeed> = {}): OpmlFeed {
  return {
    url: `https://f${n}.example/rss`,
    name: `피드 ${n}`,
    labels: [],
    registeredSourceId: null,
    ...overrides,
  }
}

const found: OpmlImportResponse = {
  feeds: [feed(1, { labels: ['AI'] }), feed(2, { name: null }), feed(3, { registeredSourceId: 4 })],
  skipped: [{ title: 'FTP 피드', xmlUrl: 'ftp://x.example/rss', reason: 'http/https 주소가 아님' }],
}

/** 파일 칸에 파일을 고른다 (jsdom은 files를 직접 넣을 수 없어 속성을 덮는다) */
async function pick(wrapper: Wrapper, file: File = new File(['<opml/>'], 'subs.opml')) {
  const input = wrapper.get('#opml-file')
  Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
  await input.trigger('change')
  await flushPromises()
  return file
}

const status = (wrapper: Wrapper) => wrapper.get('.read-status')
const registerButton = (wrapper: Wrapper) =>
  wrapper.findAll('button').find((b) => b.text().endsWith('개 등록'))
const checkboxes = (wrapper: Wrapper) =>
  wrapper.findAll<HTMLInputElement>('.candidates input[type="checkbox"]')

describe('SourceImportView', () => {
  it('소스 관리의 "OPML 가져오기"로 들어오고, 제목과 파일 칸을 보여 준다', async () => {
    stubApi(({ path }) => (path === '/api/sources' ? jsonResponse([]) : jsonResponse(found)))
    const { wrapper, router } = await mountApp('/sources')

    await wrapper
      .findAll('a')
      .find((a) => a.text() === 'OPML 가져오기')!
      .trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/sources/import')
    expect(wrapper.get('h2').text()).toBe('OPML 가져오기')
    expect(wrapper.get('label[for="opml-file"]').text()).toBe('OPML 파일')
    expect(wrapper.get('#opml-file').attributes('aria-describedby')).toBe('opml-file-hint')
    expect(document.title).toBe('OPML 가져오기 · News Aggregator')
    // 상단 메뉴의 "소스 관리"가 활성으로 보인다
    const nav = wrapper.findAll('nav a').find((a) => a.text() === '소스 관리')!
    expect(nav.classes()).toContain('router-link-active')
  })

  it('파일을 고르면 그대로 보내 후보를 보여 주고, 고를 수 있는 것은 모두 골라 둔다', async () => {
    const { fetch, requests } = controllableFetch()
    vi.stubGlobal('fetch', fetch)
    const { wrapper } = await mountApp('/sources/import')

    const file = await pick(wrapper)
    expect(requests.map((r) => [r.method, r.url])).toEqual([['POST', IMPORT]])
    expect(fetch.mock.calls[0]![1]?.body).toBe(file)
    expect(status(wrapper).attributes('aria-live')).toBe('polite')
    expect(status(wrapper).text()).toBe('파일을 읽는 중…')

    requests[0]!.respond(jsonResponse(found))
    await flushPromises()

    expect(status(wrapper).text()).toBe(
      '피드 3개를 찾았습니다. 그중 1개는 이미 등록돼 있습니다. 등록할 수 없는 항목 1개는 건너뜁니다.',
    )
    expect(wrapper.get('#opml-candidates-heading').text()).toBe('후보 3개')
    expect(wrapper.findAll('.candidates label').map((l) => l.text())).toEqual([
      '피드 1',
      'f2.example',
      '피드 3',
    ])
    expect(checkboxes(wrapper).map((c) => c.element.checked)).toEqual([true, true, false])
    expect(wrapper.get('.count').text()).toBe('2개 고름')
    expect(registerButton(wrapper)!.text()).toBe('2개 등록')
    // 건너뛴 항목은 접어서 이유와 함께 (주소는 링크가 아님)
    const skipped = wrapper.get('details.skipped')
    expect(skipped.get('summary').text()).toBe('건너뛴 항목 1개')
    expect(skipped.text()).toContain('ftp://x.example/rss')
    expect(skipped.text()).toContain('http/https 주소가 아님')
    expect(skipped.find('a').exists()).toBe(false)
  })

  it('모두 해제·모두 고르기와 체크박스로 고른 것만 센다', async () => {
    stubApi(() => jsonResponse(found))
    const { wrapper } = await mountApp('/sources/import')
    await pick(wrapper)

    const button = (text: string) => wrapper.findAll('button').find((b) => b.text() === text)!
    await button('모두 해제').trigger('click')
    expect(registerButton(wrapper)!.text()).toBe('0개 등록')
    expect(registerButton(wrapper)!.attributes('disabled')).toBeDefined()

    await checkboxes(wrapper)[1]!.setValue(true)
    expect(wrapper.get('.count').text()).toBe('1개 고름')

    await button('모두 고르기').trigger('click')
    // 이미 등록된 후보는 모두 고르기에도 들어가지 않는다
    expect(checkboxes(wrapper).map((c) => c.element.checked)).toEqual([true, true, false])
    expect(registerButton(wrapper)!.text()).toBe('2개 등록')
  })

  it('고른 후보를 차례로 등록하고, 진행·결과를 보여 주며 포커스를 옮긴다', async () => {
    const { fetch, requests } = controllableFetch()
    vi.stubGlobal('fetch', fetch)
    const { wrapper } = await mountApp('/sources/import', { attachToDocument: true })
    await pick(wrapper)
    requests[0]!.respond(jsonResponse(found))
    await flushPromises()

    await registerButton(wrapper)!.trigger('click')
    await flushPromises()

    // 누른 버튼은 진행 표시로 바뀌고 포커스도 그리로
    expect(registerButton(wrapper)).toBeUndefined()
    const progress = wrapper.get('.progress')
    expect(document.activeElement).toBe(progress.element)
    expect(progress.get('label').text()).toBe('등록 중 0 / 2')
    expect(wrapper.get('#opml-file').attributes('disabled')).toBeDefined()
    expect(checkboxes(wrapper).every((c) => c.attributes('disabled') !== undefined)).toBe(true)

    const posts = () => requests.filter((r) => r.method === 'POST' && r.url === '/api/sources')
    expect(posts().map((r) => r.body)).toEqual([
      { name: '피드 1', type: 'RSS', url: 'https://f1.example/rss', labels: ['AI'] },
    ])
    posts()[0]!.respond(jsonResponse(source(11, '피드 1'), 201))
    await flushPromises()
    expect(wrapper.get('.progress label').text()).toBe('등록 중 1 / 2')
    expect(posts()[1]!.body).toEqual({
      name: 'f2.example',
      type: 'RSS',
      url: 'https://f2.example/rss',
      labels: [],
    })
    posts()[1]!.respond(problemResponse(409, '이미 등록된 URL: https://f2.example/rss'))
    await flushPromises()

    const summary = wrapper.get('.summary')
    expect(summary.attributes('role')).toBe('status')
    expect(summary.text()).toBe('1개 등록했습니다. 1개는 등록하지 못했습니다.')
    expect(document.activeElement).toBe(summary.element)
    expect(wrapper.find('.progress').exists()).toBe(false)
    // 실패한 것만 골라 둔 채 남아 다시 누를 수 있다
    expect(registerButton(wrapper)!.text()).toBe('1개 등록')
    expect(wrapper.findAll('.candidates .state').map((s) => s.text())).toEqual([
      '✓ 등록함 · 등록한 소스 보기',
      '등록하지 못함: 이미 등록된 주소입니다.',
      '이미 등록됨 · 등록된 소스 보기',
    ])
    wrapper.unmount()
  })

  it('중지하면 보낸 요청까지만 하고 멈춘다', async () => {
    const { fetch, requests } = controllableFetch()
    vi.stubGlobal('fetch', fetch)
    const { wrapper } = await mountApp('/sources/import')
    await pick(wrapper)
    requests[0]!.respond(jsonResponse({ feeds: [feed(1), feed(2), feed(3)], skipped: [] }))
    await flushPromises()

    await registerButton(wrapper)!.trigger('click')
    const stop = wrapper.get('.progress button')
    expect(stop.text()).toBe('중지')
    await stop.trigger('click')
    expect(wrapper.get('.progress button').text()).toBe('멈추는 중…')
    expect(wrapper.get('.progress button').attributes('disabled')).toBeDefined()

    requests[1]!.respond(jsonResponse(source(11, '피드 1'), 201))
    await flushPromises()

    expect(requests).toHaveLength(2)
    expect(wrapper.get('.summary').text()).toBe('1개 등록했습니다. 2개는 보내지 않고 멈췄습니다.')
    expect(registerButton(wrapper)!.text()).toBe('2개 등록')

    // 다시 누르면 중지 버튼은 처음 모양으로
    await registerButton(wrapper)!.trigger('click')
    expect(wrapper.get('.progress button').text()).toBe('중지')
  })

  it('다른 파일을 고르면 지난 결과를 치운다', async () => {
    let response: () => Response = () => jsonResponse({ feeds: [feed(1)], skipped: [] })
    stubApi(({ method, path }) => {
      if (method === 'POST' && path === '/api/sources')
        return jsonResponse(source(11, '피드 1'), 201)
      return response()
    })
    const { wrapper } = await mountApp('/sources/import')
    await pick(wrapper)
    await registerButton(wrapper)!.trigger('click')
    await flushPromises()
    expect(wrapper.find('.summary').exists()).toBe(true)

    response = () => jsonResponse({ feeds: [feed(1), feed(2)], skipped: [] })
    await pick(wrapper)

    expect(wrapper.find('.summary').exists()).toBe(false)
    expect(wrapper.findAll('.candidates .state')).toHaveLength(0)
    expect(registerButton(wrapper)!.text()).toBe('2개 등록')
  })

  it('1MB가 넘는 파일은 보내지 않고 알린다', async () => {
    const calls = stubApi(() => jsonResponse(found))
    const { wrapper } = await mountApp('/sources/import')

    await pick(wrapper, new File([new Uint8Array(MAX_OPML_BYTES + 1)], 'big.opml'))

    expect(calls.filter((c) => c.path === IMPORT)).toEqual([])
    expect(wrapper.get('[role="alert"]').text()).toBe(
      '파일이 너무 큽니다 (최대 1MB). 파일을 나눠서 가져오세요.',
    )
  })

  it('422는 읽을 수 없다는 안내와 서버 이유를 보여 주고, 후보는 없다', async () => {
    stubApi(() => problemResponse(422, 'OPML의 피드가 500개를 넘습니다. 파일을 나눠서 가져오세요'))
    const { wrapper } = await mountApp('/sources/import')

    await pick(wrapper)

    const alert = wrapper.get('[role="alert"]')
    expect(alert.text()).toContain('OPML 파일로 읽을 수 없습니다.')
    expect(alert.get('.detail').text()).toBe(
      'OPML의 피드가 500개를 넘습니다. 파일을 나눠서 가져오세요',
    )
    expect(wrapper.find('.candidates').exists()).toBe(false)
  })

  it('피드가 없으면 알리고, 모두 등록됐으면 등록할 것이 없다', async () => {
    let response = jsonResponse({ feeds: [], skipped: [] })
    stubApi(() => response)
    const { wrapper } = await mountApp('/sources/import')

    await pick(wrapper)
    expect(status(wrapper).text()).toBe('이 파일에는 피드가 없습니다.')
    expect(wrapper.find('.candidates').exists()).toBe(false)

    response = jsonResponse({ feeds: [feed(1, { registeredSourceId: 4 })], skipped: [] })
    await pick(wrapper)
    expect(status(wrapper).text()).toBe('피드 1개를 찾았습니다. 모두 이미 등록된 피드입니다.')
    expect(registerButton(wrapper)!.attributes('disabled')).toBeDefined()
  })

  it('등록 중에 화면을 떠나면 기다리던 요청을 취소하고 더 보내지 않는다', async () => {
    const { fetch, requests } = controllableFetch()
    vi.stubGlobal('fetch', fetch)
    const { wrapper, router } = await mountApp('/sources/import')
    await pick(wrapper)
    requests[0]!.respond(jsonResponse({ feeds: [feed(1), feed(2)], skipped: [] }))
    await flushPromises()
    await registerButton(wrapper)!.trigger('click')

    await router.push('/sources/new')
    await flushPromises()

    expect(requests[1]!.signal?.aborted).toBe(true)
    expect(requests.filter((r) => r.method === 'POST' && r.url === '/api/sources')).toHaveLength(1)
  })
})
