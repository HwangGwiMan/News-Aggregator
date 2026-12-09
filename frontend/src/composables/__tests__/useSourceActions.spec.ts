import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useSourceActions } from '../useSourceActions'
import type { SourceResponse } from '@/api/types'
import { controllableFetch, jsonResponse, problemResponse, source } from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
})

function setup() {
  const { fetch, requests } = controllableFetch()
  vi.stubGlobal('fetch', fetch)
  const updated: SourceResponse[] = []
  const scope = effectScope()
  const actions = scope.run(() => useSourceActions((s) => updated.push(s)))!
  return { actions, requests, updated, scope }
}

describe('useSourceActions', () => {
  it('끄기: 반대 값을 PATCH로 보내고, 응답으로 행을 바꾸고 안내를 남긴다', async () => {
    const { actions, requests, updated } = setup()

    void actions.toggleEnabled(source(1, '뉴스', true))
    expect(actions.stateOf(1).busy).toBe('toggle')
    expect(actions.busy.value).toBe(true)
    expect(requests[0]).toMatchObject({
      url: '/api/sources/1',
      method: 'PATCH',
      body: { enabled: false },
    })

    requests[0]!.respond(jsonResponse(source(1, '뉴스', false)))
    await flushPromises()

    expect(updated.map((s) => s.enabled)).toEqual([false])
    expect(actions.stateOf(1)).toEqual({ busy: null, error: null, notice: '수집을 껐습니다.' })
    expect(actions.busy.value).toBe(false)
  })

  it('지금 수집: 본문 없이 POST하고 "1분 안에" 안내를 남긴다', async () => {
    const { actions, requests } = setup()

    void actions.fetchNow(source(2, '뉴스'))
    expect(requests[0]).toMatchObject({
      url: '/api/sources/2/fetch-now',
      method: 'POST',
      body: undefined,
    })

    requests[0]!.respond(jsonResponse(source(2, '뉴스'), 202))
    await flushPromises()
    expect(actions.stateOf(2).notice).toBe('1분 안에 수집됩니다. 결과를 자동으로 확인합니다.')
  })

  it('실패하면 그 행에만 오류를 남기고 화면 데이터는 바꾸지 않는다', async () => {
    const { actions, requests, updated } = setup()

    void actions.toggleEnabled(source(1, '뉴스'))
    requests[0]!.respond(problemResponse(404, '소스를 찾을 수 없습니다: 1'))
    await flushPromises()

    expect(updated).toEqual([])
    expect(actions.stateOf(1)).toEqual({
      busy: null,
      error: '소스를 찾을 수 없습니다: 1',
      notice: null,
    })
    expect(actions.stateOf(2)).toEqual({ busy: null, error: null, notice: null })
  })

  it('처리 중인 행은 다시 눌러도 요청을 보내지 않고, 다른 행은 보낼 수 있다', async () => {
    const { actions, requests } = setup()

    void actions.toggleEnabled(source(1, '뉴스'))
    void actions.fetchNow(source(1, '뉴스'))
    void actions.fetchNow(source(2, '다른 뉴스'))

    expect(requests.map((r) => r.url)).toEqual(['/api/sources/1', '/api/sources/2/fetch-now'])
  })

  it('clearMessages는 끝난 행의 안내·오류만 지운다', async () => {
    const { actions, requests } = setup()
    void actions.fetchNow(source(1, '하나'))
    requests[0]!.respond(jsonResponse(source(1, '하나'), 202))
    await flushPromises()
    void actions.fetchNow(source(2, '둘'))

    actions.clearMessages()

    expect(actions.stateOf(1).notice).toBeNull()
    expect(actions.stateOf(2).busy).toBe('fetchNow')
  })

  it('화면을 떠나면 진행 중인 요청을 취소하고 오류로 보여 주지 않는다', async () => {
    const { actions, requests, scope, updated } = setup()
    void actions.toggleEnabled(source(1, '뉴스'))

    scope.stop()
    await flushPromises()

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(actions.stateOf(1).error).toBeNull()
    expect(updated).toEqual([])
  })

  it('notify는 행 안내를 바꾸지만, 처리 중인 행은 건드리지 않는다', async () => {
    const { actions, requests } = setup()
    actions.notify(1, '수집했습니다.')
    expect(actions.stateOf(1)).toEqual({ busy: null, error: null, notice: '수집했습니다.' })

    void actions.toggleEnabled(source(2, '뉴스'))
    actions.notify(2, '수집했습니다.')
    expect(actions.stateOf(2)).toEqual({ busy: 'toggle', error: null, notice: null })
    requests[0]!.respond(jsonResponse(source(2, '뉴스', false)))
    await flushPromises()
  })
})
