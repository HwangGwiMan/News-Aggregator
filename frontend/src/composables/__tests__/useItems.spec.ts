import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useItems } from '../useItems'
import {
  controllableFetch,
  jsonResponse,
  page,
  problemResponse,
  queryOf,
} from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
})

/** 컴포넌트 없이 컴포저블을 실행한다. scope.stop()은 컴포넌트가 사라진 것과 같다 */
function setup(options: { ignoreAbort?: boolean } = {}) {
  const { fetch, requests } = controllableFetch(options)
  vi.stubGlobal('fetch', fetch)
  const sourceId = ref<number | null>(null)
  const scope = effectScope()
  const state = scope.run(() => useItems(sourceId, 2))!
  return { state, sourceId, requests, scope }
}

async function respond(
  request: { respond: (r: Response) => void } | undefined,
  response: Response,
) {
  request!.respond(response)
  await flushPromises()
}

describe('useItems', () => {
  it('처음에 바로 첫 페이지를 커서 없이 요청한다', async () => {
    const { state, requests } = setup()

    expect(state.loading.value).toBe(true)
    expect(requests).toHaveLength(1)
    expect(queryOf(requests[0]!.url)).toEqual({ size: '2' })

    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))

    expect(state.items.value.map((i) => i.id)).toEqual([5, 4])
    expect(state.loading.value).toBe(false)
    expect(state.loaded.value).toBe(true)
    expect(state.hasMore.value).toBe(true)
  })

  it('더 보기는 받은 커서를 그대로 보내고 뒤에 이어 붙인다', async () => {
    const { state, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))

    void state.loadMore()
    expect(queryOf(requests[1]!.url)).toEqual({ size: '2', cursor: 'C1' })
    await respond(requests[1], jsonResponse(page([3], null)))

    expect(state.items.value.map((i) => i.id)).toEqual([5, 4, 3])
    expect(state.hasMore.value).toBe(false)
  })

  it('마지막 페이지거나 불러오는 중이면 더 보기를 보내지 않는다', async () => {
    const { state, requests } = setup()

    void state.loadMore() // 첫 페이지를 불러오는 중
    expect(requests).toHaveLength(1)

    await respond(requests[0], jsonResponse(page([1], null)))
    void state.loadMore() // 마지막 페이지
    expect(requests).toHaveLength(1)
  })

  it('소스를 바꾸면 목록을 비우고 그 소스의 첫 페이지를 요청한다', async () => {
    const { state, sourceId, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))

    sourceId.value = 7
    await nextTick()

    expect(state.items.value).toEqual([])
    expect(state.loaded.value).toBe(false)
    expect(queryOf(requests[1]!.url)).toEqual({ sourceId: '7', size: '2' })

    await respond(requests[1], jsonResponse(page([9], null)))
    expect(state.items.value.map((i) => i.id)).toEqual([9])
  })

  it('소스를 바꾸면 진행 중인 이전 요청을 취소한다', async () => {
    const { sourceId, requests } = setup()

    sourceId.value = 7
    await nextTick()

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(requests[1]!.signal?.aborted).toBe(false)
  })

  it('취소된 요청의 응답이 늦게 도착해도 새 목록을 덮어쓰지 않는다', async () => {
    // 취소 신호를 무시하는 fetch: 이전 요청의 응답이 새 요청보다 늦게 도착하는 상황
    const { state, sourceId, requests } = setup({ ignoreAbort: true })
    sourceId.value = 7
    await nextTick()

    await respond(requests[1], jsonResponse(page([9], null)))
    await respond(requests[0], jsonResponse(page([5, 4], 'OLD')))

    expect(state.items.value.map((i) => i.id)).toEqual([9])
    expect(state.hasMore.value).toBe(false)
    expect(state.loading.value).toBe(false)
  })

  it('첫 페이지가 실패하면 오류를 남기고, 다시 시도하면 첫 페이지를 다시 요청한다', async () => {
    const { state, requests } = setup()
    await respond(requests[0], problemResponse(500, '서버 오류'))

    expect(state.error.value).toBeInstanceOf(Error)
    expect(state.loaded.value).toBe(false)
    expect(state.loading.value).toBe(false)

    void state.retry()
    expect(state.error.value).toBeNull()
    expect(queryOf(requests[1]!.url)).toEqual({ size: '2' })
    await respond(requests[1], jsonResponse(page([1], null)))

    expect(state.items.value.map((i) => i.id)).toEqual([1])
  })

  it('더 보기가 실패하면 받은 기사는 남기고, 다시 시도하면 같은 커서로 요청한다', async () => {
    const { state, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))
    void state.loadMore()
    await respond(requests[1], problemResponse(500, '서버 오류'))

    expect(state.items.value.map((i) => i.id)).toEqual([5, 4])
    expect(state.error.value).not.toBeNull()

    void state.retry()
    expect(queryOf(requests[2]!.url)).toEqual({ size: '2', cursor: 'C1' })
  })

  it('혹시 같은 기사가 다시 와도 한 번만 남긴다', async () => {
    const { state, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))
    void state.loadMore()
    await respond(requests[1], jsonResponse(page([4, 3], null)))

    expect(state.items.value.map((i) => i.id)).toEqual([5, 4, 3])
  })

  it('컴포넌트가 사라지면 진행 중인 요청을 취소한다', () => {
    const { requests, scope } = setup()

    scope.stop()

    expect(requests[0]!.signal?.aborted).toBe(true)
  })
})
