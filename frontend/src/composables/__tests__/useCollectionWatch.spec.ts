import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { flushPromises } from '@vue/test-utils'
import type { SourceResponse } from '@/api/types'
import {
  COLLECTION_CHECK_INTERVAL_MS as INTERVAL,
  COLLECTION_WAIT_LIMIT_MS as LIMIT,
  useCollectionWatch,
} from '../useCollectionWatch'
import { controllableFetch, jsonResponse, problemResponse, source } from '@/__tests__/support'

const NOW = '2026-12-04T01:30:00Z'

beforeEach(() => {
  vi.useFakeTimers({ now: new Date(NOW), toFake: ['setTimeout', 'clearTimeout', 'Date'] })
})

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

/** 다음 수집 시각이 지난(곧 수집) 소스 */
const due = (id: number, overrides: Partial<SourceResponse> = {}) =>
  source(id, `소스 ${id}`, true, { nextFetchAt: NOW, ...overrides })
/** 수집기가 가져가 다음 수집 시각만 미룬 소스 (결과는 아직) */
const claimed = (id: number, overrides: Partial<SourceResponse> = {}) =>
  source(id, `소스 ${id}`, true, { nextFetchAt: '2026-12-04T02:00:00Z', ...overrides })
const collected = (id: number, overrides: Partial<SourceResponse> = {}) =>
  claimed(id, { lastFetchedAt: '2026-12-04T01:31:00Z', ...overrides })

function setup(initial: SourceResponse[], options: { ignoreAbort?: boolean } = {}) {
  const { fetch, requests } = controllableFetch(options)
  vi.stubGlobal('fetch', fetch)
  const sources = ref<SourceResponse[]>(initial)
  const loaded = ref(true)
  const paused = ref(false)
  const collectedCalls: [number, boolean][] = []
  const scope = effectScope()
  const watch = scope.run(() =>
    useCollectionWatch({
      sources,
      loaded,
      paused,
      apply: (list) => (sources.value = list),
      onCollected: (s, ok) => collectedCalls.push([s.id, ok]),
    }),
  )!
  return { sources, loaded, paused, requests, collectedCalls, scope, watch }
}

async function tick(ms = INTERVAL): Promise<void> {
  await vi.advanceTimersByTimeAsync(ms)
}

async function respond(request: { respond: (r: Response) => void } | undefined, list: unknown) {
  request!.respond(jsonResponse(list))
  await flushPromises()
}

describe('useCollectionWatch', () => {
  it('결과를 기다리는 소스가 없으면 요청하지 않는다', async () => {
    const { requests, scope } = setup([
      source(1, '경향'),
      source(2, '꺼짐', false, { nextFetchAt: NOW }),
    ])
    await tick(INTERVAL * 10)
    expect(requests).toHaveLength(0)
    scope.stop()
  })

  it('곧 수집할 소스가 있으면 15초마다 목록을 다시 받고, 결과가 기록되면 알리고 멈춘다', async () => {
    const { requests, collectedCalls, sources, scope } = setup([due(1), source(2, '그대로')])

    await tick(INTERVAL - 1)
    expect(requests).toHaveLength(0)
    await tick(1)
    expect(requests.map((r) => r.url)).toEqual(['/api/sources'])

    // 수집기가 가져갔지만 결과는 아직: 다음 수집 시각만 미래로 바뀜 → 계속 기다림
    await respond(requests[0], [claimed(1), source(2, '그대로')])
    expect(sources.value[0]!.nextFetchAt).toBe('2026-12-04T02:00:00Z')
    expect(collectedCalls).toEqual([])
    await tick()
    expect(requests).toHaveLength(2)

    await respond(requests[1], [collected(1), source(2, '그대로')])
    expect(collectedCalls).toEqual([[1, true]])
    await tick(INTERVAL * 5)
    expect(requests).toHaveLength(2)
    scope.stop()
  })

  it('실패로 기록되면 실패로 알린다', async () => {
    const { requests, collectedCalls, scope } = setup([due(1)])
    await tick()
    await respond(requests[0], [collected(1, { consecutiveFailures: 1, lastError: 'HTTP 404' })])
    expect(collectedCalls).toEqual([[1, false]])
    scope.stop()
  })

  it('이미 수집한 적 있는 소스도 마지막 수집 시각이 바뀌어야 결과로 본다', async () => {
    const before = '2026-12-04T01:00:00Z'
    const { requests, collectedCalls, scope } = setup([due(1, { lastFetchedAt: before })])
    await tick()
    await respond(requests[0], [claimed(1, { lastFetchedAt: before })])
    expect(collectedCalls).toEqual([])

    await tick()
    await respond(requests[1], [collected(1)])
    expect(collectedCalls).toEqual([[1, true]])
    scope.stop()
  })

  it('기다리던 소스를 끄면 알리지 않고 그만 기다린다', async () => {
    const { requests, collectedCalls, sources, scope } = setup([due(1)])
    sources.value = [due(1, { enabled: false })]
    await nextTick()
    await tick(INTERVAL * 3)
    expect(requests).toHaveLength(0)
    expect(collectedCalls).toEqual([])
    scope.stop()
  })

  it('목록이 바뀌어 곧 수집할 소스가 생기면 기다리기 시작한다 (지금 수집 응답 등)', async () => {
    const { requests, sources, scope } = setup([source(1, '경향')])
    sources.value = [due(1)]
    await nextTick()
    await tick()
    expect(requests).toHaveLength(1)
    scope.stop()
  })

  it('확인이 실패해도 다음 주기에 다시 받는다', async () => {
    const { requests, sources, scope } = setup([due(1)])
    await tick()
    requests[0]!.respond(problemResponse(500, '서버 오류'))
    await flushPromises()
    expect(sources.value).toEqual([due(1)])
    await tick()
    expect(requests).toHaveLength(2)
    scope.stop()
  })

  it('5분이 지나도 결과가 없으면 그만 확인하고, restart로 다시 센다', async () => {
    const { requests, watch, scope } = setup([due(1)])
    // 응답은 늘 "아직"
    for (let elapsed = 0; elapsed < LIMIT; elapsed += INTERVAL) {
      await tick()
      await respond(requests[requests.length - 1], [claimed(1)])
    }
    const count = requests.length
    await tick(INTERVAL * 5)
    expect(requests).toHaveLength(count)

    watch.restart()
    await nextTick()
    await tick()
    expect(requests).toHaveLength(count + 1)
    scope.stop()
  })

  it('restart(id)는 그 소스의 한도만 다시 센다', async () => {
    const { requests, sources, watch, scope } = setup([due(1)])
    await tick(LIMIT)
    await respond(requests[requests.length - 1], [claimed(1)])
    await tick(INTERVAL * 2)
    const count = requests.length

    watch.restart(2) // 기다리지 않는 소스
    await nextTick()
    await tick()
    expect(requests).toHaveLength(count)

    watch.restart(1)
    await nextTick()
    await tick()
    expect(requests).toHaveLength(count + 1)
    expect(sources.value).toEqual([claimed(1)])
    scope.stop()
  })

  it('한도를 넘긴 뒤에도 결과가 보이면(새로 고침 등) 알린다', async () => {
    const { collectedCalls, sources, scope } = setup([due(1)])
    await tick(LIMIT + INTERVAL)
    sources.value = [collected(1)]
    await nextTick()
    expect(collectedCalls).toEqual([[1, true]])
    scope.stop()
  })

  it('멈추면(행 버튼 처리 중·새로 고침 중) 진행 중인 확인을 버리고, 풀리면 한 주기 뒤 다시 받는다', async () => {
    const { requests, paused, sources, scope } = setup([due(1)], { ignoreAbort: true })
    await tick()
    paused.value = true
    await nextTick()
    expect(requests[0]!.signal?.aborted).toBe(true)

    // 취소된 요청의 응답이 늦게 와도 화면을 바꾸지 않는다
    await respond(requests[0], [collected(1)])
    expect(sources.value).toEqual([due(1)])
    await tick(INTERVAL * 3)
    expect(requests).toHaveLength(1)

    paused.value = false
    await nextTick()
    await tick()
    expect(requests).toHaveLength(2)
    scope.stop()
  })

  it('목록을 받기 전에는 확인하지 않는다', async () => {
    const { requests, loaded, scope } = setup([due(1)])
    loaded.value = false
    await nextTick()
    await tick(INTERVAL * 3)
    expect(requests).toHaveLength(0)
    scope.stop()
  })

  it('사라지면 진행 중인 확인을 취소한다', async () => {
    const { requests, scope } = setup([due(1)])
    await tick()
    scope.stop()
    expect(requests[0]!.signal?.aborted).toBe(true)
  })
})
