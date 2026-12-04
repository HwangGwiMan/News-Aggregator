import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useSources } from '../useSources'
import { controllableFetch, jsonResponse, problemResponse, source } from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
})

function setup(options: { ignoreAbort?: boolean } = {}) {
  const { fetch, requests } = controllableFetch(options)
  vi.stubGlobal('fetch', fetch)
  const scope = effectScope()
  const state = scope.run(() => useSources())!
  return { state, requests, scope }
}

describe('useSources', () => {
  it('처음에 바로 소스 목록을 불러온다', async () => {
    const { state, requests } = setup()
    expect(state.loading.value).toBe(true)
    expect(requests[0]!.url).toBe('/api/sources')

    requests[0]!.respond(jsonResponse([source(1, '뉴스')]))
    await flushPromises()

    expect(state.sources.value.map((s) => s.name)).toEqual(['뉴스'])
    expect(state.loaded.value).toBe(true)
    expect(state.loading.value).toBe(false)
  })

  it('실패하면 오류를 남기고, 다시 불러오면 지운다', async () => {
    const { state, requests } = setup()
    requests[0]!.respond(problemResponse(500, '서버 오류'))
    await flushPromises()
    expect(state.error.value).not.toBeNull()

    void state.reload()
    expect(state.error.value).toBeNull()
    requests[1]!.respond(jsonResponse([]))
    await flushPromises()

    expect(state.loaded.value).toBe(true)
    expect(state.sources.value).toEqual([])
  })

  it('다시 불러오면 앞 요청을 취소하고, 늦게 온 옛 응답은 버린다', async () => {
    const { state, requests } = setup({ ignoreAbort: true })
    void state.reload()
    expect(requests[0]!.signal?.aborted).toBe(true)

    requests[1]!.respond(jsonResponse([source(2, '새 목록')]))
    await flushPromises()
    requests[0]!.respond(jsonResponse([source(1, '옛 목록')]))
    await flushPromises()

    expect(state.sources.value.map((s) => s.name)).toEqual(['새 목록'])
  })

  it('컴포넌트가 사라지면 진행 중인 요청을 취소한다', () => {
    const { requests, scope } = setup()

    scope.stop()

    expect(requests[0]!.signal?.aborted).toBe(true)
  })

  it('replace는 같은 id의 행만 응답으로 바꾼다', async () => {
    const { state, requests } = setup()
    requests[0]!.respond(jsonResponse([source(1, '하나'), source(2, '둘')]))
    await flushPromises()

    state.replace(source(2, '둘', false))

    expect(state.sources.value.map((s) => [s.name, s.enabled])).toEqual([
      ['하나', true],
      ['둘', false],
    ])
  })
})
