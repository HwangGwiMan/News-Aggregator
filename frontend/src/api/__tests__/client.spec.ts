import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  ApiError,
  NetworkError,
  describeError,
  getBlob,
  getJson,
  isAbortError,
  readCsrfToken,
  readRetryAfter,
  sendBlob,
  sendJson,
  setUnauthorizedHandler,
} from '../client'
import { jsonResponse, noContentResponse, problemResponse } from '@/__tests__/support'

function setCookie(name: string, value: string) {
  document.cookie = `${name}=${value}; path=/`
}

function clearCookie(name: string) {
  document.cookie = `${name}=; path=/; expires=Thu, 01 Jan 1970 00:00:00 GMT`
}

afterEach(() => {
  vi.unstubAllGlobals()
  setUnauthorizedHandler(null)
  clearCookie('XSRF-TOKEN')
  clearCookie('OTHER')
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

describe('sendBlob', () => {
  it('파일을 바이트 그대로 본문으로 보내고 JSON Content-Type은 붙이지 않는다 (CSRF 헤더는 붙임)', async () => {
    setCookie('XSRF-TOKEN', 'token-1')
    const fetch = stubFetch(async () => jsonResponse({ feeds: [], skipped: [] }))
    const file = new File([new Uint8Array([0xc7, 0xd1])], 'subs.opml')

    await expect(sendBlob('POST', '/api/sources/opml-import', file)).resolves.toEqual({
      feeds: [],
      skipped: [],
    })

    const [url, init] = fetch.mock.calls[0]!
    const headers = new Headers(init?.headers)
    expect(url).toBe('/api/sources/opml-import')
    expect(init?.method).toBe('POST')
    expect(init?.body).toBe(file)
    expect(headers.has('Content-Type')).toBe(false)
    expect(headers.get('X-XSRF-TOKEN')).toBe('token-1')
    expect(headers.get('Accept')).toContain('application/problem+json')
  })

  it('토큰이 새로 생긴 403이면 같은 파일로 한 번 다시 보낸다', async () => {
    const fetch = stubFetch(async (_url, init) => {
      if (!new Headers(init?.headers).has('X-XSRF-TOKEN')) {
        setCookie('XSRF-TOKEN', 'issued-by-403')
        return problemResponse(403, 'CSRF 토큰이 없거나 맞지 않습니다')
      }
      return jsonResponse({ feeds: [], skipped: [] })
    })
    const file = new File(['<opml/>'], 'subs.opml')

    await sendBlob('POST', '/api/sources/opml-import', file)

    expect(fetch).toHaveBeenCalledTimes(2)
    expect(fetch.mock.calls[1]![1]?.body).toBe(file)
  })
})

describe('getBlob', () => {
  it('본문을 Blob으로, 헤더와 함께 돌려준다 (JSON으로 읽지 않음)', async () => {
    stubFetch(
      async () =>
        new Response('<opml version="2.0"/>', {
          headers: {
            'Content-Type': 'text/x-opml; charset=UTF-8',
            'Content-Disposition': 'attachment; filename="news-aggregator-20261210.opml"',
          },
        }),
    )

    const file = await getBlob('/api/sources/opml')

    expect(await file.blob.text()).toBe('<opml version="2.0"/>')
    expect(file.headers.get('Content-Disposition')).toContain('news-aggregator-20261210.opml')
  })

  it('오류 응답은 getJson과 같이 ApiError, 401이면 로그인 처리를 부른다', async () => {
    const onUnauthorized = vi.fn<() => void>()
    setUnauthorizedHandler(onUnauthorized)
    stubFetch(async () => problemResponse(401, '로그인이 필요합니다'))

    const error = await getBlob('/api/sources/opml').catch((e: unknown) => e)

    expect((error as ApiError).status).toBe(401)
    expect(onUnauthorized).toHaveBeenCalledOnce()
  })
})

describe('CSRF 토큰', () => {
  it('바꾸는 요청에 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 보낸다', async () => {
    setCookie('OTHER', 'x')
    setCookie('XSRF-TOKEN', 'token-1')
    const fetch = stubFetch(async () => jsonResponse({ id: 1 }))

    await sendJson('PATCH', '/api/sources/1', { enabled: false })

    expect(new Headers(fetch.mock.calls[0]![1]?.headers).get('X-XSRF-TOKEN')).toBe('token-1')
  })

  it('토큰을 저장해 두지 않고 요청마다 쿠키에서 읽는다 (로그인하면 서버가 토큰을 바꾼다)', async () => {
    const fetch = stubFetch(async () => noContentResponse())

    setCookie('XSRF-TOKEN', 'before-login')
    await sendJson('POST', '/api/auth/login', { username: 'a', password: 'b' })
    setCookie('XSRF-TOKEN', 'after-login')
    await sendJson('POST', '/api/auth/logout')

    const sent = fetch.mock.calls.map(([, init]) => new Headers(init?.headers).get('X-XSRF-TOKEN'))
    expect(sent).toEqual(['before-login', 'after-login'])
  })

  it('GET에는 보내지 않는다', async () => {
    setCookie('XSRF-TOKEN', 'token-1')
    const fetch = stubFetch(async () => jsonResponse([]))

    await getJson('/api/sources')

    expect(new Headers(fetch.mock.calls[0]![1]?.headers).has('X-XSRF-TOKEN')).toBe(false)
  })

  it('쿠키가 없으면 헤더 없이 보낸다', async () => {
    const fetch = stubFetch(async () => jsonResponse({ id: 1 }))

    await sendJson('POST', '/api/sources/1/fetch-now')

    expect(new Headers(fetch.mock.calls[0]![1]?.headers).has('X-XSRF-TOKEN')).toBe(false)
  })

  it('쿠키 값의 퍼센트 인코딩을 푼다', () => {
    setCookie('XSRF-TOKEN', 'a%2Fb')
    expect(readCsrfToken()).toBe('a/b')
  })

  it('403을 받았는데 그 응답으로 새 토큰 쿠키가 생겼으면 새 토큰으로 한 번 다시 보낸다', async () => {
    // 서버는 CSRF 검사에서 거절한 응답에도 토큰 쿠키가 없으면 새로 내려 준다
    const fetch = stubFetch(async (_url, init) => {
      if (!new Headers(init?.headers).has('X-XSRF-TOKEN')) {
        setCookie('XSRF-TOKEN', 'issued-by-403')
        return problemResponse(403, 'CSRF 토큰이 없거나 맞지 않습니다')
      }
      return noContentResponse()
    })

    await expect(
      sendJson('POST', '/api/auth/login', { username: 'a', password: 'b' }),
    ).resolves.toBeUndefined()

    expect(fetch).toHaveBeenCalledTimes(2)
    expect(new Headers(fetch.mock.calls[1]![1]?.headers).get('X-XSRF-TOKEN')).toBe('issued-by-403')
    expect(fetch.mock.calls[1]![1]?.body).toBe('{"username":"a","password":"b"}')
  })

  it('토큰이 그대로인 403은 다시 보내지 않는다', async () => {
    setCookie('XSRF-TOKEN', 'same')
    const fetch = stubFetch(async () => problemResponse(403, '거절'))

    const error = await sendJson('POST', '/api/sources', {}).catch((e: unknown) => e)

    expect((error as ApiError).status).toBe(403)
    expect(fetch).toHaveBeenCalledTimes(1)
  })
})

describe('본문 없는 응답과 401', () => {
  it('204면 본문을 읽지 않고 undefined를 돌려준다', async () => {
    stubFetch(async () => noContentResponse())

    await expect(sendJson('POST', '/api/auth/logout')).resolves.toBeUndefined()
  })

  it('401이면 등록한 처리를 부르고 ApiError(401)로 끝난다', async () => {
    const handler = vi.fn<() => void>()
    setUnauthorizedHandler(handler)
    stubFetch(async () => problemResponse(401, '로그인이 필요합니다'))

    const error = await getJson('/api/items').catch((e: unknown) => e)

    expect(handler).toHaveBeenCalledTimes(1)
    expect(error).toMatchObject({ status: 401, message: '로그인이 필요합니다' })
  })

  it('ignoreUnauthorized면 401이어도 부르지 않는다 (비밀번호 틀림, 로그인 확인)', async () => {
    const handler = vi.fn<() => void>()
    setUnauthorizedHandler(handler)
    stubFetch(async () => problemResponse(401, '아이디 또는 비밀번호가 맞지 않습니다'))

    await sendJson('POST', '/api/auth/login', {}, undefined, { ignoreUnauthorized: true }).catch(
      () => {},
    )
    await getJson('/api/auth/me', {}, undefined, { ignoreUnauthorized: true }).catch(() => {})

    expect(handler).not.toHaveBeenCalled()
  })

  it('401이 아닌 오류에는 부르지 않는다', async () => {
    const handler = vi.fn<() => void>()
    setUnauthorizedHandler(handler)
    stubFetch(async () => problemResponse(403, '거절'))

    await getJson('/api/items').catch(() => {})

    expect(handler).not.toHaveBeenCalled()
  })
})

describe('Retry-After', () => {
  it('429의 Retry-After(초)를 ApiError에 담는다', async () => {
    stubFetch(async () => {
      const response = problemResponse(429, '로그인 시도가 너무 많습니다')
      response.headers.set('Retry-After', '840')
      return response
    })

    const error = await sendJson('POST', '/api/auth/login', {}).catch((e: unknown) => e)

    expect(error).toMatchObject({ status: 429, retryAfterSeconds: 840 })
  })

  it('없거나 초가 아니면 null (날짜 형식은 우리 서버가 쓰지 않는다)', () => {
    expect(readRetryAfter(null)).toBeNull()
    expect(readRetryAfter('Wed, 21 Oct 2026 07:28:00 GMT')).toBeNull()
    expect(readRetryAfter('-1')).toBeNull()
    expect(readRetryAfter(' 30 ')).toBe(30)
  })
})
