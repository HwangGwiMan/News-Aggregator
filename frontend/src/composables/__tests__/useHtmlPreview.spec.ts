import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useHtmlPreview } from '../useHtmlPreview'
import type { HtmlPreviewRequest, HtmlPreviewResponse } from '@/api/types'
import { controllableFetch, jsonResponse, problemResponse } from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
})

function setup(options: { ignoreAbort?: boolean } = {}) {
  const { fetch, requests } = controllableFetch(options)
  vi.stubGlobal('fetch', fetch)
  const scope = effectScope()
  const preview = scope.run(() => useHtmlPreview())!
  return { preview, requests, scope }
}

function request(url: string): HtmlPreviewRequest {
  return {
    url,
    html: {
      itemSelector: 'li',
      linkSelector: null,
      titleSelector: null,
      summarySelector: null,
      publishedAtSelector: null,
      timeZone: null,
    },
  }
}

function result(overrides: Partial<HtmlPreviewResponse> = {}): HtmlPreviewResponse {
  return {
    finalUrl: null,
    matchedCount: 1,
    maxItems: 200,
    articleCount: 1,
    articles: [
      { position: 1, title: '기사', url: 'https://a.example/1', summary: null, publishedAt: null },
    ],
    skippedCount: 0,
    skipped: [],
    ...overrides,
  }
}

describe('useHtmlPreview', () => {
  it('POST로 보내고, 기다리는 동안 loading, 끝나면 결과와 그 결과를 만든 요청을 남긴다', async () => {
    const { preview, requests } = setup()

    void preview.run(request('https://a.example'))
    expect(preview.loading.value).toBe(true)
    expect(requests[0]).toMatchObject({
      url: '/api/sources/html-preview',
      method: 'POST',
      body: request('https://a.example'),
    })

    requests[0]!.respond(jsonResponse(result()))
    await flushPromises()

    expect(preview.loading.value).toBe(false)
    expect(preview.result.value).toEqual(result())
    expect(preview.failure.value).toBeNull()
    expect(preview.request.value).toEqual(request('https://a.example'))
  })

  it('실패하면 결과 대신 실패 종류를 남긴다', async () => {
    const { preview, requests } = setup()

    void preview.run(request('https://a.example'))
    requests[0]!.respond(problemResponse(422, '기사 선택자에 맞는 요소가 없음 (li)'))
    await flushPromises()

    expect(preview.result.value).toBeNull()
    expect(preview.failure.value).toMatchObject({ kind: 'input' })
    expect(preview.request.value).toEqual(request('https://a.example'))
  })

  it('다시 미리보면 이전 결과를 지우고, 이전 요청을 취소한다', async () => {
    const { preview, requests } = setup()
    void preview.run(request('https://a.example'))
    requests[0]!.respond(jsonResponse(result()))
    await flushPromises()

    void preview.run(request('https://b.example'))
    expect(preview.result.value).toBeNull()
    expect(preview.request.value).toBeNull()

    void preview.run(request('https://c.example'))
    expect(requests[1]!.signal?.aborted).toBe(true)
    requests[2]!.respond(jsonResponse(result({ matchedCount: 3 })))
    await flushPromises()
    expect(preview.result.value?.matchedCount).toBe(3)
    expect(preview.request.value?.url).toBe('https://c.example')
  })

  it('늦게 도착한 이전 응답은 버린다', async () => {
    const { preview, requests } = setup({ ignoreAbort: true })
    void preview.run(request('https://a.example'))
    void preview.run(request('https://b.example'))

    requests[1]!.respond(jsonResponse(result({ matchedCount: 2 })))
    await flushPromises()
    requests[0]!.respond(jsonResponse(result({ matchedCount: 1 })))
    await flushPromises()

    expect(preview.result.value?.matchedCount).toBe(2)
    expect(preview.request.value?.url).toBe('https://b.example')
    expect(preview.loading.value).toBe(false)
  })

  it('화면을 떠나면(scope 정리) 기다리던 요청을 취소하고 아무것도 남기지 않는다', async () => {
    const { preview, requests, scope } = setup()
    void preview.run(request('https://a.example'))

    scope.stop()
    await flushPromises()

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(preview.failure.value).toBeNull()
  })

  it('adoptFinalUrl: 최종 주소를 돌려주고, 결과를 그 주소로 미리본 것으로 바꾼다', async () => {
    const { preview, requests } = setup()
    void preview.run(request('http://a.example'))
    requests[0]!.respond(jsonResponse(result({ finalUrl: 'https://www.a.example/news' })))
    await flushPromises()

    expect(preview.adoptFinalUrl()).toBe('https://www.a.example/news')
    expect(preview.request.value?.url).toBe('https://www.a.example/news')
    expect(preview.result.value?.finalUrl).toBeNull()
    expect(preview.result.value?.articles).toHaveLength(1)
    // 한 번 바꾸면 더 바꿀 것이 없다
    expect(preview.adoptFinalUrl()).toBeNull()
  })

  it('adoptFinalUrl: 한글 도메인은 주소 칸에 넣을 모양(한글)으로 돌려주고 요청 기록도 같게', async () => {
    const { preview, requests } = setup()
    void preview.run(request('http://한글.kr'))
    requests[0]!.respond(jsonResponse(result({ finalUrl: 'https://xn--bj0bj06e.kr/news' })))
    await flushPromises()

    expect(preview.adoptFinalUrl()).toBe('https://한글.kr/news')
    expect(preview.request.value?.url).toBe('https://한글.kr/news')
  })
})
