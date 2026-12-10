import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useOpmlImport } from '../useOpmlImport'
import type { OpmlImportResponse } from '@/api/types'
import { controllableFetch, jsonResponse, problemResponse } from '@/__tests__/support'
import { MAX_OPML_BYTES } from '@/utils/opml'

afterEach(() => {
  vi.unstubAllGlobals()
})

function setup(options: { ignoreAbort?: boolean } = {}) {
  const { fetch, requests } = controllableFetch(options)
  vi.stubGlobal('fetch', fetch)
  const scope = effectScope()
  const importer = scope.run(() => useOpmlImport())!
  return { importer, fetch, requests, scope }
}

function result(url = 'https://a.example/rss'): OpmlImportResponse {
  return { feeds: [{ url, name: '에이', labels: [], registeredSourceId: null }], skipped: [] }
}

const file = (text = '<opml/>') => new File([text], 'subs.opml')

describe('useOpmlImport', () => {
  it('파일을 그대로 POST로 보내고, 기다리는 동안 loading, 끝나면 후보를 남긴다', async () => {
    const { importer, fetch, requests } = setup()
    const picked = file()

    void importer.read(picked)
    expect(importer.loading.value).toBe(true)
    expect(requests[0]).toMatchObject({ url: '/api/sources/opml-import', method: 'POST' })
    expect(fetch.mock.calls[0]![1]?.body).toBe(picked)

    requests[0]!.respond(jsonResponse(result()))
    await flushPromises()

    expect(importer.loading.value).toBe(false)
    expect(importer.result.value).toEqual(result())
    expect(importer.failure.value).toBeNull()
  })

  it('1MB를 넘는 파일은 보내지 않고 바로 실패로', async () => {
    const { importer, fetch } = setup()

    await importer.read(new File([new Uint8Array(MAX_OPML_BYTES + 1)], 'big.opml'))

    expect(fetch).not.toHaveBeenCalled()
    expect(importer.loading.value).toBe(false)
    expect(importer.failure.value?.title).toContain('파일이 너무 큽니다')
  })

  it('실패하면 후보 대신 이유를 남긴다', async () => {
    const { importer, requests } = setup()

    void importer.read(file())
    requests[0]!.respond(problemResponse(422, 'OPML 파일이 아닙니다 (최상위 요소가 <opml>이 아님)'))
    await flushPromises()

    expect(importer.result.value).toBeNull()
    expect(importer.failure.value).toEqual({
      title: 'OPML 파일로 읽을 수 없습니다.',
      detail: 'OPML 파일이 아닙니다 (최상위 요소가 <opml>이 아님)',
    })
  })

  it('다른 파일을 고르면 이전 결과·실패를 지우고 이전 요청을 취소한다', async () => {
    const { importer, requests } = setup()
    void importer.read(file())
    requests[0]!.respond(jsonResponse(result()))
    await flushPromises()

    void importer.read(file())
    expect(importer.result.value).toBeNull()
    void importer.read(file())
    expect(requests[1]!.signal?.aborted).toBe(true)
    requests[2]!.respond(problemResponse(422, '읽을 수 없음'))
    await flushPromises()
    expect(importer.failure.value).not.toBeNull()

    // 너무 큰 파일을 골라도 앞의 결과는 지운다
    await importer.read(new File([new Uint8Array(MAX_OPML_BYTES + 1)], 'big.opml'))
    expect(importer.failure.value?.title).toContain('파일이 너무 큽니다')
    expect(importer.result.value).toBeNull()
  })

  it('기다리는 중에 너무 큰 파일을 고르면 이전 요청을 취소하고 loading을 끝낸다', async () => {
    const { importer, requests } = setup({ ignoreAbort: true })
    void importer.read(file())

    await importer.read(new File([new Uint8Array(MAX_OPML_BYTES + 1)], 'big.opml'))
    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(importer.loading.value).toBe(false)

    // 늦게 온 이전 응답은 버린다
    requests[0]!.respond(jsonResponse(result()))
    await flushPromises()
    expect(importer.result.value).toBeNull()
    expect(importer.failure.value?.title).toContain('파일이 너무 큽니다')
  })

  it('늦게 도착한 이전 응답·실패는 버린다', async () => {
    const { importer, requests } = setup({ ignoreAbort: true })
    void importer.read(file())
    void importer.read(file())

    requests[1]!.respond(jsonResponse(result('https://b.example/rss')))
    await flushPromises()
    requests[0]!.respond(problemResponse(422, '읽을 수 없음'))
    await flushPromises()

    expect(importer.result.value?.feeds[0]?.url).toBe('https://b.example/rss')
    expect(importer.failure.value).toBeNull()
    expect(importer.loading.value).toBe(false)
  })

  it('화면을 떠나면(scope 정리) 기다리던 요청을 취소한다', async () => {
    const { importer, requests, scope } = setup()
    void importer.read(file())

    scope.stop()
    await flushPromises()

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(importer.failure.value).toBeNull()
  })
})
