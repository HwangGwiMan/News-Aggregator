import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useFeedDiscovery } from '../useFeedDiscovery'
import type { FeedDiscoveryResponse } from '@/api/types'
import { controllableFetch, jsonResponse, problemResponse } from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
})

function setup(options: { ignoreAbort?: boolean } = {}) {
  const { fetch, requests } = controllableFetch(options)
  vi.stubGlobal('fetch', fetch)
  const scope = effectScope()
  const discovery = scope.run(() => useFeedDiscovery())!
  return { discovery, requests, scope }
}

function result(url = 'https://a.example/rss'): FeedDiscoveryResponse {
  return {
    finalUrl: null,
    feeds: [{ url, title: '에이', type: 'RSS', registeredSourceId: null }],
  }
}

describe('useFeedDiscovery', () => {
  it('POST로 보내고, 기다리는 동안 loading, 끝나면 결과와 찾은 주소를 남긴다', async () => {
    const { discovery, requests } = setup()

    void discovery.run('https://a.example')
    expect(discovery.loading.value).toBe(true)
    expect(requests[0]).toMatchObject({
      url: '/api/sources/feed-discovery',
      method: 'POST',
      body: { url: 'https://a.example' },
    })
    // 기다리는 동안은 아직 결과가 없으므로 찾은 주소도 없다
    expect(discovery.searchedUrl.value).toBeNull()

    requests[0]!.respond(jsonResponse(result()))
    await flushPromises()

    expect(discovery.loading.value).toBe(false)
    expect(discovery.result.value).toEqual(result())
    expect(discovery.failure.value).toBeNull()
    expect(discovery.searchedUrl.value).toBe('https://a.example')
  })

  it('실패하면 결과 대신 실패 종류를 남긴다', async () => {
    const { discovery, requests } = setup()

    void discovery.run('https://a.example')
    requests[0]!.respond(problemResponse(422, '피드도 HTML 페이지도 아님'))
    await flushPromises()

    expect(discovery.loading.value).toBe(false)
    expect(discovery.result.value).toBeNull()
    expect(discovery.failure.value).toMatchObject({ kind: 'input' })
  })

  it('다시 찾으면 이전 결과·실패를 지우고, 이전 요청을 취소한다', async () => {
    const { discovery, requests } = setup()
    void discovery.run('https://a.example')
    requests[0]!.respond(jsonResponse(result()))
    await flushPromises()

    void discovery.run('https://b.example')
    expect(discovery.result.value).toBeNull()
    expect(discovery.searchedUrl.value).toBeNull()
    requests[1]!.respond(problemResponse(422, '피드도 HTML 페이지도 아님'))
    await flushPromises()

    void discovery.run('https://c.example')
    expect(discovery.failure.value).toBeNull()
    void discovery.run('https://d.example')
    expect(requests[2]!.signal?.aborted).toBe(true)
    requests[3]!.respond(jsonResponse(result('https://d.example/rss')))
    await flushPromises()
    expect(discovery.result.value?.feeds[0]?.url).toBe('https://d.example/rss')
    expect(discovery.searchedUrl.value).toBe('https://d.example')
  })

  it('늦게 도착한 이전 응답은 버린다', async () => {
    const { discovery, requests } = setup({ ignoreAbort: true })
    void discovery.run('https://a.example')
    void discovery.run('https://b.example')

    requests[1]!.respond(jsonResponse(result('https://b.example/rss')))
    await flushPromises()
    requests[0]!.respond(jsonResponse(result('https://a.example/rss')))
    await flushPromises()

    expect(discovery.result.value?.feeds[0]?.url).toBe('https://b.example/rss')
    expect(discovery.searchedUrl.value).toBe('https://b.example')
    expect(discovery.loading.value).toBe(false)
  })

  it('늦게 도착한 이전 실패도 버린다', async () => {
    const { discovery, requests } = setup({ ignoreAbort: true })
    void discovery.run('https://a.example')
    void discovery.run('https://b.example')

    requests[0]!.respond(problemResponse(422, '피드도 HTML 페이지도 아님'))
    await flushPromises()

    expect(discovery.failure.value).toBeNull()
    expect(discovery.loading.value).toBe(true)
  })

  it('clear: 진행 중인 요청을 취소하고 결과를 모두 치운다', async () => {
    const { discovery, requests } = setup()
    void discovery.run('https://a.example')
    requests[0]!.respond(jsonResponse(result()))
    await flushPromises()

    discovery.clear()
    expect(discovery.result.value).toBeNull()
    expect(discovery.searchedUrl.value).toBeNull()

    void discovery.run('https://b.example')
    discovery.clear()
    await flushPromises()
    expect(requests[1]!.signal?.aborted).toBe(true)
    expect(discovery.loading.value).toBe(false)
    expect(discovery.failure.value).toBeNull()
    expect(discovery.searchedUrl.value).toBeNull()
  })

  it('화면을 떠나면(scope 정리) 기다리던 요청을 취소하고 아무것도 남기지 않는다', async () => {
    const { discovery, requests, scope } = setup()
    void discovery.run('https://a.example')

    scope.stop()
    await flushPromises()

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(discovery.failure.value).toBeNull()
  })
})
