import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { authState, ensureAuthChecked, resetAuth } from '../auth'
import { controllableFetch, jsonResponse, problemResponse } from '@/__tests__/support'

beforeEach(() => {
  resetAuth()
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('ensureAuthChecked', () => {
  it('로그인했으면 아이디를 기억하고, 다음에는 묻지 않는다', async () => {
    const fetch = vi.fn<typeof globalThis.fetch>(async () => jsonResponse({ username: 'dev' }))
    vi.stubGlobal('fetch', fetch)

    await expect(ensureAuthChecked()).resolves.toEqual({
      status: 'authenticated',
      username: 'dev',
    })
    await ensureAuthChecked()

    expect(fetch).toHaveBeenCalledTimes(1)
    expect(authState.value).toEqual({ status: 'authenticated', username: 'dev' })
  })

  it('동시에 여러 번 불러도 요청은 하나', async () => {
    const { fetch, requests } = controllableFetch()
    vi.stubGlobal('fetch', fetch)

    const first = ensureAuthChecked()
    const second = ensureAuthChecked()
    expect(requests).toHaveLength(1)
    expect(requests[0]!.url).toBe('/api/auth/me')
    requests[0]!.respond(jsonResponse({ username: 'dev' }))

    expect(await first).toEqual(await second)
  })

  it('401이면 로그인 안 함', async () => {
    vi.stubGlobal('fetch', async () => problemResponse(401, '로그인이 필요합니다'))

    await expect(ensureAuthChecked()).resolves.toEqual({ status: 'anonymous' })
  })

  it('401이 아닌 이유로 실패하면 확인 전으로 두고, 다음에 다시 묻는다', async () => {
    const fetch = vi.fn<typeof globalThis.fetch>(async () => {
      throw new TypeError('Failed to fetch')
    })
    vi.stubGlobal('fetch', fetch)

    await expect(ensureAuthChecked()).resolves.toEqual({ status: 'unknown' })
    await ensureAuthChecked()

    expect(fetch).toHaveBeenCalledTimes(2)
  })
})
