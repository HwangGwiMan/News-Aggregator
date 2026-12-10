import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useOpmlExport } from '../useOpmlExport'
import { controllableFetch, problemResponse } from '@/__tests__/support'
import * as download from '@/utils/download'

let saved: { blob: Blob; name: string }[]

beforeEach(() => {
  saved = []
  vi.spyOn(download, 'saveBlob').mockImplementation((blob, name) => {
    saved.push({ blob, name })
  })
})
afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function setup() {
  const { fetch, requests } = controllableFetch()
  vi.stubGlobal('fetch', fetch)
  const scope = effectScope()
  const exporter = scope.run(() => useOpmlExport())!
  return { exporter, requests, scope }
}

const opmlResponse = (disposition: string | null) =>
  new Response('<opml version="2.0"/>', {
    headers: {
      'Content-Type': 'text/x-opml; charset=UTF-8',
      ...(disposition === null ? {} : { 'Content-Disposition': disposition }),
    },
  })

describe('useOpmlExport', () => {
  it('GET으로 받아 서버가 알려 준 이름으로 내려받게 한다', async () => {
    const { exporter, requests } = setup()

    void exporter.download()
    expect(exporter.loading.value).toBe(true)
    expect(requests[0]).toMatchObject({ url: '/api/sources/opml', method: 'GET' })
    requests[0]!.respond(opmlResponse('attachment; filename="news-aggregator-20261210.opml"'))
    await flushPromises()

    expect(exporter.loading.value).toBe(false)
    expect(saved.map((s) => s.name)).toEqual(['news-aggregator-20261210.opml'])
    expect(await saved[0]!.blob.text()).toBe('<opml version="2.0"/>')
    expect(exporter.savedAs.value).toBe('news-aggregator-20261210.opml')
    expect(exporter.error.value).toBeNull()
  })

  it('이름을 알려 주지 않으면 기본 이름', async () => {
    const { exporter, requests } = setup()
    void exporter.download()
    requests[0]!.respond(opmlResponse(null))
    await flushPromises()
    expect(saved.map((s) => s.name)).toEqual(['news-aggregator.opml'])
  })

  it('실패하면 내려받지 않고 이유를 남긴다. 다시 누르면 지운다. 받는 중에는 다시 보내지 않는다', async () => {
    const { exporter, requests } = setup()
    void exporter.download()
    void exporter.download()
    expect(requests).toHaveLength(1)
    requests[0]!.respond(problemResponse(500, '서버 오류'))
    await flushPromises()

    expect(saved).toEqual([])
    expect(exporter.error.value).toBe('서버 오류')
    expect(exporter.savedAs.value).toBeNull()

    void exporter.download()
    expect(exporter.error.value).toBeNull()
    requests[1]!.respond(opmlResponse(null))
    await flushPromises()
    expect(exporter.savedAs.value).toBe('news-aggregator.opml')
  })

  it('화면을 떠나면 받던 요청을 취소하고 알리지 않는다', async () => {
    const { exporter, requests, scope } = setup()
    void exporter.download()

    scope.stop()
    await flushPromises()

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(exporter.error.value).toBeNull()
    expect(saved).toEqual([])
  })
})
