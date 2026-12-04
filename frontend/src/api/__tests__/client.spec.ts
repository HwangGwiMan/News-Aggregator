import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, NetworkError, describeError, getJson, isAbortError, sendJson } from '../client'
import { jsonResponse, problemResponse } from '@/__tests__/support'

afterEach(() => {
  vi.unstubAllGlobals()
})

function stubFetch(impl: (url: string, init?: RequestInit) => Promise<Response>) {
  const fetch = vi.fn<typeof globalThis.fetch>((input, init) => impl(String(input), init))
  vi.stubGlobal('fetch', fetch)
  return fetch
}

describe('getJson', () => {
  it('값이 있는 쿼리만 보내고 인코딩한다', async () => {
    const fetch = stubFetch(async () => jsonResponse({}))

    await getJson('/api/items', {
      sourceId: 3,
      cursor: 'a+b/c=',
      size: undefined,
      empty: '',
      none: null,
    })

    expect(fetch.mock.calls[0]![0]).toBe('/api/items?sourceId=3&cursor=a%2Bb%2Fc%3D')
  })

  it('쿼리가 없으면 경로만 보낸다', async () => {
    const fetch = stubFetch(async () => jsonResponse([]))

    await getJson('/api/sources')

    expect(fetch.mock.calls[0]![0]).toBe('/api/sources')
  })

  it('오류 응답 형식도 받겠다고 Accept 헤더를 보낸다', async () => {
    const fetch = stubFetch(async () => jsonResponse({}))

    await getJson('/api/items')

    const headers = new Headers(fetch.mock.calls[0]![1]?.headers)
    expect(headers.get('Accept')).toContain('application/problem+json')
  })

  it('2xx면 JSON 본문을 돌려준다', async () => {
    stubFetch(async () => jsonResponse({ items: [], nextCursor: null }))

    await expect(getJson('/api/items')).resolves.toEqual({ items: [], nextCursor: null })
  })

  it('ProblemDetail 오류는 ApiError(상태, detail, errors)로 바꾼다', async () => {
    stubFetch(async () =>
      problemResponse(400, '요청 값이 올바르지 않습니다.', {
        errors: [{ field: 'name', message: '비어 있을 수 없습니다' }],
      }),
    )

    const error = await getJson('/api/sources').catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 400, message: '요청 값이 올바르지 않습니다.' })
    expect((error as ApiError).errors).toEqual([
      { field: 'name', message: '비어 있을 수 없습니다' },
    ])
  })

  it('JSON이 아닌 오류 응답은 상태 코드로 문구를 만든다', async () => {
    stubFetch(async () => new Response('Internal Server Error', { status: 500 }))

    const error = await getJson('/api/items').catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 500, problem: null })
    expect((error as ApiError).message).toBe('서버 오류가 발생했습니다. (HTTP 500)')
  })

  it.each([502, 503, 504])(
    '본문 없는 %i는 백엔드에 닿지 못한 것이므로 연결할 수 없다고 안내한다',
    async (status) => {
      // 백엔드가 꺼져 있으면 Vite 개발 프록시가 502를 돌려준다.
      stubFetch(async () => new Response('', { status }))

      const error = await getJson('/api/items').catch((e: unknown) => e)

      expect((error as ApiError).message).toBe(
        `서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요. (HTTP ${status})`,
      )
    },
  )

  it('응답을 받지 못하면 NetworkError', async () => {
    stubFetch(async () => {
      throw new TypeError('Failed to fetch')
    })

    const error = await getJson('/api/items').catch((e: unknown) => e)

    expect(error).toBeInstanceOf(NetworkError)
    expect((error as NetworkError).cause).toBeInstanceOf(TypeError)
  })

  it('취소된 요청은 NetworkError로 바꾸지 않고 그대로 던진다', async () => {
    stubFetch(async () => {
      throw new DOMException('Aborted', 'AbortError')
    })

    const error = await getJson('/api/items').catch((e: unknown) => e)

    expect(error).not.toBeInstanceOf(NetworkError)
    expect(isAbortError(error)).toBe(true)
  })
})

describe('describeError', () => {
  it('ApiError와 NetworkError는 그 메시지를 보여 준다', () => {
    expect(describeError(new ApiError(404, { detail: '소스를 찾을 수 없음' }))).toBe(
      '소스를 찾을 수 없음',
    )
    expect(describeError(new NetworkError(null))).toBe('서버에 연결할 수 없습니다.')
  })

  it('검증 실패면 어느 값이 왜 틀렸는지 덧붙인다', () => {
    const error = new ApiError(400, {
      detail: '입력값이 올바르지 않습니다',
      errors: [
        { field: 'sourceId', message: '형식이 올바르지 않습니다' },
        { field: 'size', message: '100 이하여야 합니다' },
      ],
    })

    expect(describeError(error)).toBe(
      '입력값이 올바르지 않습니다 (sourceId: 형식이 올바르지 않습니다, size: 100 이하여야 합니다)',
    )
  })

  it('예상하지 못한 오류는 내부 메시지를 숨긴다', () => {
    expect(describeError(new Error('Cannot read properties of undefined'))).toBe(
      '알 수 없는 오류가 발생했습니다.',
    )
  })
})

describe('sendJson', () => {
  it('메서드와 JSON 본문, Content-Type을 보낸다', async () => {
    const fetch = stubFetch(async () => jsonResponse({ id: 1 }))

    await expect(sendJson('PATCH', '/api/sources/1', { enabled: false })).resolves.toEqual({
      id: 1,
    })

    const [url, init] = fetch.mock.calls[0]!
    const headers = new Headers(init?.headers)
    expect(url).toBe('/api/sources/1')
    expect(init?.method).toBe('PATCH')
    expect(init?.body).toBe('{"enabled":false}')
    expect(headers.get('Content-Type')).toBe('application/json')
    expect(headers.get('Accept')).toContain('application/problem+json')
  })

  it('본문이 없으면 Content-Type도 보내지 않는다', async () => {
    const fetch = stubFetch(async () => jsonResponse({ id: 1 }, 202))

    await expect(sendJson('POST', '/api/sources/1/fetch-now')).resolves.toEqual({ id: 1 })

    const init = fetch.mock.calls[0]![1]
    expect(init?.body).toBeUndefined()
    expect(new Headers(init?.headers).has('Content-Type')).toBe(false)
  })

  it('오류 응답과 네트워크 오류는 getJson과 같이 바꾼다', async () => {
    stubFetch(async () => problemResponse(404, '소스를 찾을 수 없습니다: 9'))
    const apiError = await sendJson('POST', '/api/sources/9/fetch-now').catch((e: unknown) => e)
    expect(apiError).toBeInstanceOf(ApiError)
    expect((apiError as ApiError).status).toBe(404)
    expect((apiError as ApiError).message).toBe('소스를 찾을 수 없습니다: 9')

    stubFetch(async () => {
      throw new TypeError('Failed to fetch')
    })
    await expect(sendJson('PATCH', '/api/sources/1', {})).rejects.toBeInstanceOf(NetworkError)
  })
})
