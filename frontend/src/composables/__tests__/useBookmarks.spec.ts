import { afterEach, describe, expect, it, vi } from 'vitest'
import { effectScope, reactive } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { useBookmarks } from '../useBookmarks'
import type { ItemResponse } from '@/api/types'
import { controllableFetch, item, noContentResponse, problemResponse } from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
})

/** 화면처럼 서버가 받아들이면 목록의 기사 값을 고친다 */
function setup(...list: ItemResponse[]) {
  const { fetch, requests } = controllableFetch()
  vi.stubGlobal('fetch', fetch)
  const items = list.map((i) => reactive(i))
  const confirmed: [number, boolean][] = []
  const scope = effectScope()
  const bookmarks = scope.run(() =>
    useBookmarks((id, value) => {
      confirmed.push([id, value])
      const target = items.find((i) => i.id === id)
      if (target) target.bookmarked = value
    }),
  )!
  return { bookmarks, items, requests, confirmed, scope }
}

describe('useBookmarks', () => {
  it('누르면 응답 전에 바로 바뀌고, PUT이 성공하면 목록의 기사 값도 고친다', async () => {
    const { bookmarks, items, requests, confirmed } = setup(item(1))
    const [first] = items

    bookmarks.toggle(first!)
    expect(bookmarks.isBookmarked(first!)).toBe(true)
    expect(requests).toHaveLength(1)
    expect(requests[0]).toMatchObject({ url: '/api/items/1/bookmark', method: 'PUT' })

    requests[0]!.respond(noContentResponse())
    await flushPromises()

    expect(confirmed).toEqual([[1, true]])
    expect(first!.bookmarked).toBe(true)
    expect(bookmarks.isBookmarked(first!)).toBe(true)
  })

  it('요청이 끝난 뒤 다시 누르면 새 요청을 보낸다', async () => {
    const { bookmarks, items, requests } = setup(item(1))
    const [first] = items

    bookmarks.toggle(first!)
    requests[0]!.respond(noContentResponse())
    await flushPromises()

    bookmarks.toggle(first!)
    expect(bookmarks.isBookmarked(first!)).toBe(false)
    expect(requests).toHaveLength(2)
    expect(requests[1]).toMatchObject({ url: '/api/items/1/bookmark', method: 'DELETE' })
  })

  it('즐겨찾기한 기사를 누르면 DELETE로 뺀다', async () => {
    const { bookmarks, items, requests, confirmed } = setup(item(2, { bookmarked: true }))

    bookmarks.toggle(items[0]!)
    expect(bookmarks.isBookmarked(items[0]!)).toBe(false)
    expect(requests[0]).toMatchObject({ url: '/api/items/2/bookmark', method: 'DELETE' })

    requests[0]!.respond(noContentResponse())
    await flushPromises()
    expect(confirmed).toEqual([[2, false]])
  })

  it('실패하면 서버 값으로 되돌리고 이유를 남긴다. 다시 누르면 이유를 지운다', async () => {
    const { bookmarks, items, requests, confirmed } = setup(item(1))
    const [first] = items

    bookmarks.toggle(first!)
    requests[0]!.respond(problemResponse(404, '기사를 찾을 수 없습니다: 1'))
    await flushPromises()

    expect(bookmarks.isBookmarked(first!)).toBe(false)
    expect(confirmed).toEqual([])
    expect(bookmarks.errors.get(1)).toBe('즐겨찾기를 바꾸지 못했습니다. 기사를 찾을 수 없습니다: 1')

    bookmarks.toggle(first!)
    expect(bookmarks.errors.has(1)).toBe(false)
    expect(bookmarks.isBookmarked(first!)).toBe(true)
    expect(requests).toHaveLength(2)
  })

  it('요청 중에 다시 누르면 원하는 값만 바꾸고, 응답 뒤 서버 값과 다를 때만 한 번 더 보낸다', async () => {
    const { bookmarks, items, requests, confirmed } = setup(item(1))
    const [first] = items

    bookmarks.toggle(first!) // 켬 → PUT
    bookmarks.toggle(first!) // 끔 (기다림)
    expect(bookmarks.isBookmarked(first!)).toBe(false)
    expect(requests).toHaveLength(1)

    requests[0]!.respond(noContentResponse())
    await flushPromises()
    // 서버는 켜졌는데 마지막에 누른 값은 끔 → DELETE
    expect(requests).toHaveLength(2)
    expect(requests[1]).toMatchObject({ method: 'DELETE' })
    expect(bookmarks.isBookmarked(first!)).toBe(false)

    requests[1]!.respond(noContentResponse())
    await flushPromises()
    expect(confirmed).toEqual([
      [1, true],
      [1, false],
    ])
    expect(requests).toHaveLength(2)
  })

  it('요청 중에 두 번 더 눌러 처음 누른 값으로 돌아오면 더 보내지 않는다', async () => {
    const { bookmarks, items, requests, confirmed } = setup(item(1))
    const [first] = items

    bookmarks.toggle(first!)
    bookmarks.toggle(first!)
    bookmarks.toggle(first!)
    expect(bookmarks.isBookmarked(first!)).toBe(true)

    requests[0]!.respond(noContentResponse())
    await flushPromises()
    expect(requests).toHaveLength(1)
    expect(confirmed).toEqual([[1, true]])
  })

  it('이어서 보낸 요청이 실패하면 마지막으로 받아들여진 값으로 되돌린다', async () => {
    const { bookmarks, items, requests } = setup(item(1))
    const [first] = items

    bookmarks.toggle(first!)
    bookmarks.toggle(first!)
    requests[0]!.respond(noContentResponse()) // 켜짐은 받아들여짐
    await flushPromises()
    requests[1]!.fail(new TypeError('Failed to fetch')) // 끄기는 실패
    await flushPromises()

    expect(bookmarks.isBookmarked(first!)).toBe(true)
    expect(bookmarks.errors.get(1)).toContain('즐겨찾기를 바꾸지 못했습니다.')
  })

  it('기사마다 따로 보낸다', () => {
    const { bookmarks, items, requests } = setup(item(1), item(2))

    bookmarks.toggle(items[0]!)
    bookmarks.toggle(items[1]!)
    expect(requests.map((r) => r.url)).toEqual(['/api/items/1/bookmark', '/api/items/2/bookmark'])
  })

  it('화면을 떠나면 기다리던 요청을 취소하고 오류로 남기지 않는다', async () => {
    const { bookmarks, items, requests, scope } = setup(item(1))

    bookmarks.toggle(items[0]!)
    scope.stop()
    await flushPromises()

    expect(requests[0]!.signal?.aborted).toBe(true)
    expect(bookmarks.errors.size).toBe(0)
  })
})
