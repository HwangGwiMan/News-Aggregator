import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useItems, type ItemFilter } from '../useItems'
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
  const filter = ref<ItemFilter | null>({ sourceId: null, q: null })
  const scope = effectScope()
  const state = scope.run(() => useItems(filter, 2))!
  /** 소스만 바꾼다 (검색어는 그대로) */
  const setSource = (sourceId: number | null) => {
    filter.value = { sourceId, q: filter.value?.q ?? null }
  }
  return { state, filter, setSource, requests, scope }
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
    const { state, setSource, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))

    setSource(7)
    await nextTick()

    expect(state.items.value).toEqual([])
    expect(state.loaded.value).toBe(false)
    expect(queryOf(requests[1]!.url)).toEqual({ sourceId: '7', size: '2' })

    await respond(requests[1], jsonResponse(page([9], null)))
    expect(state.items.value.map((i) => i.id)).toEqual([9])
  })

  it('소스를 바꾸면 진행 중인 이전 요청을 취소한다', async () => {
    const { setSource, requests } = setup()

    setSource(7)
    await nextTick()

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(requests[1]!.signal?.aborted).toBe(false)
  })

  it('취소된 요청의 응답이 늦게 도착해도 새 목록을 덮어쓰지 않는다', async () => {
    // 취소 신호를 무시하는 fetch: 이전 요청의 응답이 새 요청보다 늦게 도착하는 상황
    const { state, setSource, requests } = setup({ ignoreAbort: true })
    setSource(7)
    await nextTick()

    await respond(requests[1], jsonResponse(page([9], null)))
    await respond(requests[0], jsonResponse(page([5, 4], 'OLD')))

    expect(state.items.value.map((i) => i.id)).toEqual([9])
    expect(state.hasMore.value).toBe(false)
    expect(state.loading.value).toBe(false)
  })

  it('검색어를 함께 보내고, 검색어가 바뀌면 첫 페이지부터 다시 요청한다', async () => {
    const { state, filter, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))

    filter.value = { sourceId: 7, q: '경제 금리' }
    await nextTick()

    expect(state.items.value).toEqual([])
    expect(queryOf(requests[1]!.url)).toEqual({ sourceId: '7', q: '경제 금리', size: '2' })
    await respond(requests[1], jsonResponse(page([9], 'C2')))

    void state.loadMore()
    expect(queryOf(requests[2]!.url)).toEqual({
      sourceId: '7',
      q: '경제 금리',
      cursor: 'C2',
      size: '2',
    })
  })

  it('조건 객체가 새로 만들어져도 값이 같으면 다시 요청하지 않는다', async () => {
    const { filter, requests } = setup()
    await respond(requests[0], jsonResponse(page([5], null)))

    filter.value = { sourceId: null, q: null }
    await nextTick()

    expect(requests).toHaveLength(1)
  })

  it('라벨을 함께 보내고, 라벨만 바뀌어도 첫 페이지부터 다시 요청한다', async () => {
    const { state, filter, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))

    filter.value = { sourceId: null, q: '경제', label: 'AI' }
    await nextTick()
    expect(queryOf(requests[1]!.url)).toEqual({ q: '경제', label: 'AI', size: '2' })
    await respond(requests[1], jsonResponse(page([9], 'C2')))

    void state.loadMore()
    expect(queryOf(requests[2]!.url)).toEqual({ q: '경제', label: 'AI', cursor: 'C2', size: '2' })
    await respond(requests[2], jsonResponse(page([8], null)))

    filter.value = { sourceId: null, q: '경제', label: '경제' }
    await nextTick()
    expect(state.items.value).toEqual([])
    expect(queryOf(requests[3]!.url)).toEqual({ q: '경제', label: '경제', size: '2' })
  })

  it('라벨이 없는 조건(빠짐)과 null은 같은 조건이다', async () => {
    const { filter, requests } = setup()
    await respond(requests[0], jsonResponse(page([5], null)))

    filter.value = { sourceId: null, q: null, label: null }
    await nextTick()

    expect(requests).toHaveLength(1)
  })

  it('조건이 null이면 진행 중인 요청을 취소하고 목록을 비운 채 요청하지 않는다', async () => {
    const { state, filter, requests } = setup()
    await respond(requests[0], jsonResponse(page([5], 'C1')))
    void state.loadMore()

    filter.value = null
    await nextTick()

    expect(requests[1]!.signal?.aborted).toBe(true)
    expect(requests).toHaveLength(2)
    expect(state.items.value).toEqual([])
    expect(state.loading.value).toBe(false)
    expect(state.loaded.value).toBe(false)
    expect(state.hasMore.value).toBe(false)

    filter.value = { sourceId: null, q: '경제' }
    await nextTick()
    expect(queryOf(requests[2]!.url)).toEqual({ q: '경제', size: '2' })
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

  it('reload는 이어 붙인 목록을 비우고 첫 페이지부터 커서 없이 다시 불러온다', async () => {
    const { state, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], 'C1')))
    void state.loadMore()
    await respond(requests[1], jsonResponse(page([3, 2], 'C2')))

    void state.reload()
    expect(state.items.value).toEqual([])
    expect(state.loaded.value).toBe(false)
    expect(queryOf(requests[2]!.url)).toEqual({ size: '2' })

    await respond(requests[2], jsonResponse(page([6, 5], 'C3')))
    expect(state.items.value.map((i) => i.id)).toEqual([6, 5])
    expect(state.loaded.value).toBe(true)
  })

  it('즐겨찾기만 보는 조건을 보내고, 바뀌면 다시 요청한다. 빠짐과 false는 같은 조건이다', async () => {
    const { filter, requests } = setup()
    await respond(requests[0], jsonResponse(page([5], null)))

    filter.value = { sourceId: null, q: null, bookmarked: false }
    await nextTick()
    expect(requests).toHaveLength(1)

    filter.value = { sourceId: null, q: null, bookmarked: true }
    await nextTick()
    expect(queryOf(requests[1]!.url)).toEqual({ bookmarked: 'true', size: '2' })

    filter.value = { sourceId: null, q: null }
    await nextTick()
    expect(queryOf(requests[2]!.url)).toEqual({ size: '2' })
  })

  it('setBookmarked는 목록의 그 기사 값만 바꾼다 (없는 id는 무시)', async () => {
    const { state, requests } = setup()
    await respond(requests[0], jsonResponse(page([5, 4], null)))

    state.setBookmarked(4, true)
    state.setBookmarked(99, true)

    expect(state.items.value.map((i) => [i.id, i.bookmarked])).toEqual([
      [5, false],
      [4, true],
    ])
  })
})
