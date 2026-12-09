import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { flushPromises } from '@vue/test-utils'
import type { ItemResponse } from '@/api/types'
import { useNewItemsCheck, NEW_ITEMS_CHECK_INTERVAL_MS as INTERVAL } from '../useNewItemsCheck'
import type { ItemFilter } from '../useItems'
import {
  controllableFetch,
  item,
  jsonResponse,
  problemResponse,
  queryOf,
} from '@/__tests__/support'

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] })
})

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

/** 목록(items, loaded)은 테스트가 직접 정한다. useItems가 내놓는 값과 같은 모양 */
function setup(start: { items?: ItemResponse[]; loaded?: boolean; ignoreAbort?: boolean } = {}) {
  const { fetch, requests } = controllableFetch({ ignoreAbort: start.ignoreAbort })
  vi.stubGlobal('fetch', fetch)
  const filter = ref<ItemFilter | null>({ sourceId: 3, q: '경제', label: 'AI' })
  const items = ref<ItemResponse[]>(start.items ?? [item(5), item(4)])
  const loaded = ref(start.loaded ?? true)
  const scope = effectScope()
  const { hasNew } = scope.run(() => useNewItemsCheck(filter, items, loaded))!
  return { hasNew, filter, items, loaded, requests, scope }
}

const firstPage = (...list: ItemResponse[]) => jsonResponse({ items: list, nextCursor: null })

async function tick(): Promise<void> {
  await vi.advanceTimersByTimeAsync(INTERVAL)
}

describe('useNewItemsCheck', () => {
  it('한 주기마다 같은 조건으로 맨 위 한 건만 요청한다', async () => {
    const { requests, scope } = setup()
    expect(requests).toHaveLength(0)

    await tick()
    expect(requests).toHaveLength(1)
    expect(queryOf(requests[0]!.url)).toEqual({
      sourceId: '3',
      q: '경제',
      label: 'AI',
      size: '1',
    })
    scope.stop()
  })

  it('맨 위 기사보다 앞인 기사가 오면 새 기사가 있다고 알리고, 더 확인하지 않는다', async () => {
    const { hasNew, requests, scope } = setup()
    await tick()
    requests[0]!.respond(firstPage(item(6)))
    await flushPromises()

    expect(hasNew.value).toBe(true)
    await tick()
    await tick()
    expect(requests).toHaveLength(1)
    scope.stop()
  })

  it('맨 위 기사가 그대로면 알리지 않고 다음 주기에 다시 확인한다', async () => {
    const { hasNew, requests, scope } = setup()
    await tick()
    requests[0]!.respond(firstPage(item(5)))
    await flushPromises()
    expect(hasNew.value).toBe(false)

    await tick()
    expect(requests).toHaveLength(2)
    scope.stop()
  })

  it('표시 시각이 늦으면 id가 작아도 새 기사다', async () => {
    const { hasNew, requests, scope } = setup()
    await tick()
    requests[0]!.respond(firstPage(item(1, { displayAt: '2026-12-04T01:00:00.000001Z' })))
    await flushPromises()
    expect(hasNew.value).toBe(true)
    scope.stop()
  })

  it('목록보다 뒤인 기사만 오면(지금 맨 위가 더 새 기사) 알리지 않는다', async () => {
    const { hasNew, requests, scope } = setup()
    await tick()
    requests[0]!.respond(firstPage(item(9, { displayAt: '2026-12-03T00:00:00Z' })))
    await flushPromises()
    expect(hasNew.value).toBe(false)
    scope.stop()
  })

  it('목록이 비어 있었으면 한 건이라도 오면 새 기사, 여전히 없으면 아니다', async () => {
    const { hasNew, requests, scope } = setup({ items: [] })
    await tick()
    requests[0]!.respond(firstPage())
    await flushPromises()
    expect(hasNew.value).toBe(false)

    await tick()
    requests[1]!.respond(firstPage(item(1)))
    await flushPromises()
    expect(hasNew.value).toBe(true)
    scope.stop()
  })

  it('확인이 실패해도 알리지 않고 다음 주기에 다시 확인한다', async () => {
    const { hasNew, requests, scope } = setup()
    await tick()
    requests[0]!.respond(problemResponse(500, '서버 오류'))
    await flushPromises()
    expect(hasNew.value).toBe(false)

    await tick()
    expect(requests).toHaveLength(2)
    scope.stop()
  })

  it('첫 페이지를 받기 전이나 조건이 없으면 확인하지 않는다', async () => {
    const { requests, scope } = setup({ loaded: false })
    await tick()
    expect(requests).toHaveLength(0)
    scope.stop()

    const other = setup()
    other.filter.value = null
    await nextTick()
    await tick()
    expect(other.requests).toHaveLength(0)
    other.scope.stop()
  })

  it('목록을 다시 불러오면(loaded가 false가 됨) 진행 중인 확인을 취소하고, 알림을 내리고 처음부터 다시 센다', async () => {
    const { hasNew, items, loaded, requests, scope } = setup()
    await tick()
    requests[0]!.respond(firstPage(item(6)))
    await flushPromises()
    expect(hasNew.value).toBe(true)

    // 다시 불러오기 시작
    loaded.value = false
    await nextTick()
    expect(hasNew.value).toBe(false)
    await tick()
    expect(requests).toHaveLength(1)

    // 받음: 새 맨 위는 6
    items.value = [item(6), item(5)]
    loaded.value = true
    await nextTick()
    await tick()
    expect(requests).toHaveLength(2)
    requests[1]!.respond(firstPage(item(6)))
    await flushPromises()
    expect(hasNew.value).toBe(false)

    // 확인 중에 다시 불러오면 그 확인은 취소되고 결과를 쓰지 않는다
    await tick()
    loaded.value = false
    await nextTick()
    expect(requests[2]!.signal?.aborted).toBe(true)
    expect(hasNew.value).toBe(false)
    scope.stop()
  })

  it('사라지면 진행 중인 확인을 취소한다', async () => {
    const { requests, scope } = setup()
    await tick()
    scope.stop()
    expect(requests[0]!.signal?.aborted).toBe(true)
  })

  it('취소한 확인의 응답이 늦게 와도 쓰지 않는다', async () => {
    const { hasNew, loaded, requests, scope } = setup({ ignoreAbort: true })
    await tick()
    loaded.value = false
    await nextTick()
    expect(requests[0]!.signal?.aborted).toBe(true)

    requests[0]!.respond(firstPage(item(6)))
    await flushPromises()
    expect(hasNew.value).toBe(false)
    scope.stop()
  })
})
