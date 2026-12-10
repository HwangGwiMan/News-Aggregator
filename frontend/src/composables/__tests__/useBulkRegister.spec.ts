import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useBulkRegister } from '../useBulkRegister'
import type { OpmlFeed } from '@/api/types'
import { setUnauthorizedHandler } from '@/api/client'
import { controllableFetch, jsonResponse, problemResponse, source } from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
  setUnauthorizedHandler(null)
})

function setup() {
  const { fetch, requests } = controllableFetch()
  vi.stubGlobal('fetch', fetch)
  const scope = effectScope()
  const bulk = scope.run(() => useBulkRegister())!
  return { bulk, requests, scope }
}

function feed(n: number, overrides: Partial<OpmlFeed> = {}): OpmlFeed {
  return {
    url: `https://f${n}.example/rss`,
    name: `피드 ${n}`,
    labels: [],
    registeredSourceId: null,
    ...overrides,
  }
}

describe('useBulkRegister', () => {
  it('하나씩 차례로 보낸다: 앞 요청이 끝나야 다음 요청', async () => {
    const { bulk, requests } = setup()
    const done = bulk.run([feed(1, { labels: ['AI'] }), feed(2, { name: null })])

    expect(bulk.running.value).toBe(true)
    expect(requests).toHaveLength(1)
    expect(requests[0]).toMatchObject({
      url: '/api/sources',
      method: 'POST',
      body: { name: '피드 1', type: 'RSS', url: 'https://f1.example/rss', labels: ['AI'] },
    })
    expect(bulk.states.value.get('https://f1.example/rss')).toEqual({ status: 'registering' })
    expect(bulk.progress.value).toEqual({ done: 0, total: 2 })

    requests[0]!.respond(jsonResponse(source(11, '피드 1'), 201))
    await flushPromises()
    expect(bulk.states.value.get('https://f1.example/rss')).toEqual({
      status: 'registered',
      sourceId: 11,
    })
    expect(bulk.progress.value).toEqual({ done: 1, total: 2 })
    expect(requests).toHaveLength(2)
    // 이름이 없는 후보는 호스트로
    expect((requests[1]!.body as { name: string }).name).toBe('f2.example')

    requests[1]!.respond(jsonResponse(source(12, 'f2.example'), 201))
    await done

    expect(bulk.running.value).toBe(false)
    expect(bulk.summary.value).toBe('2개 등록했습니다.')
  })

  it('실패한 후보는 이유를 남기고 다음으로 넘어간다', async () => {
    const { bulk, requests } = setup()
    const done = bulk.run([feed(1), feed(2), feed(3)])

    requests[0]!.respond(problemResponse(409, '이미 등록된 URL: https://f1.example/rss'))
    await flushPromises()
    requests[1]!.respond(
      problemResponse(400, '입력값이 올바르지 않습니다', {
        errors: [{ field: 'name', message: '100자 이하여야 합니다' }],
      }),
    )
    await flushPromises()
    requests[2]!.respond(jsonResponse(source(13, '피드 3'), 201))
    await done

    expect(bulk.states.value.get('https://f1.example/rss')).toEqual({
      status: 'failed',
      message: '이미 등록된 주소입니다.',
    })
    expect(bulk.states.value.get('https://f2.example/rss')).toEqual({
      status: 'failed',
      message: '입력값이 올바르지 않습니다 (name: 100자 이하여야 합니다)',
    })
    expect(bulk.summary.value).toBe('1개 등록했습니다. 2개는 등록하지 못했습니다.')
  })

  it('중지하면 보낸 요청은 기다리고(취소하지 않음) 그다음부터 보내지 않는다', async () => {
    const { bulk, requests } = setup()
    const done = bulk.run([feed(1), feed(2), feed(3)])

    bulk.stop()
    expect(requests[0]!.signal?.aborted).toBe(false)
    requests[0]!.respond(jsonResponse(source(11, '피드 1'), 201))
    await done

    expect(requests).toHaveLength(1)
    expect(bulk.states.value.get('https://f1.example/rss')?.status).toBe('registered')
    expect(bulk.states.value.has('https://f2.example/rss')).toBe(false)
    expect(bulk.summary.value).toBe('1개 등록했습니다. 2개는 보내지 않고 멈췄습니다.')
  })

  it('서버에 닿지 못하거나 401이면 남은 것도 실패할 것이므로 멈춘다', async () => {
    const { bulk, requests } = setup()
    let done = bulk.run([feed(1), feed(2)])
    requests[0]!.fail(new TypeError('Failed to fetch'))
    await done
    expect(requests).toHaveLength(1)
    expect(bulk.states.value.get('https://f1.example/rss')).toEqual({
      status: 'failed',
      message: '서버에 연결할 수 없습니다.',
    })
    expect(bulk.summary.value).toBe(
      '0개 등록했습니다. 1개는 등록하지 못했습니다. 1개는 보내지 않고 멈췄습니다.',
    )

    setUnauthorizedHandler(() => {})
    done = bulk.run([feed(3), feed(4)])
    requests[1]!.respond(problemResponse(401, '로그인이 필요합니다'))
    await done
    expect(requests).toHaveLength(2)
  })

  it('다시 누르면 넘긴 후보만 보낸다 (실패한 것 다시 보내기). 진행 중에는 다시 시작하지 않는다', async () => {
    const { bulk, requests } = setup()
    const done = bulk.run([feed(1)])
    void bulk.run([feed(2)])
    expect(requests).toHaveLength(1)
    requests[0]!.respond(problemResponse(500, '서버 오류'))
    await done

    const again = bulk.run([feed(1)])
    expect(bulk.summary.value).toBeNull()
    expect(bulk.states.value.get('https://f1.example/rss')).toEqual({ status: 'registering' })
    requests[1]!.respond(jsonResponse(source(11, '피드 1'), 201))
    await again
    expect(bulk.summary.value).toBe('1개 등록했습니다.')
    expect(bulk.progress.value).toEqual({ done: 1, total: 1 })
  })

  it('reset: 지난 결과를 치운다 (등록 중에는 하지 않음)', async () => {
    const { bulk, requests } = setup()
    const done = bulk.run([feed(1)])
    bulk.reset()
    expect(bulk.states.value.size).toBe(1)
    requests[0]!.respond(jsonResponse(source(11, '피드 1'), 201))
    await done

    bulk.reset()
    expect(bulk.states.value.size).toBe(0)
    expect(bulk.summary.value).toBeNull()
    expect(bulk.progress.value).toEqual({ done: 0, total: 0 })
  })

  it('화면을 떠나면 기다리던 요청을 취소하고 더 보내지 않는다', async () => {
    const { bulk, requests, scope } = setup()
    const done = bulk.run([feed(1), feed(2)])

    scope.stop()
    await done

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(requests).toHaveLength(1)
    expect(bulk.states.value.has('https://f1.example/rss')).toBe(false)
    expect(bulk.running.value).toBe(false)
  })
})
