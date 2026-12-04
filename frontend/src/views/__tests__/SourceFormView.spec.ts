import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  jsonResponse,
  mountApp,
  problemResponse,
  source,
  stubApi,
  type ApiCall,
} from '@/__tests__/support'

beforeEach(() => {
  vi.useFakeTimers({ now: new Date('2026-12-04T01:30:00Z'), toFake: ['Date'] })
})
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

type Wrapper = Awaited<ReturnType<typeof mountApp>>['wrapper']

async function fill(wrapper: Wrapper, values: { name?: string; url?: string; interval?: string }) {
  if (values.name !== undefined) await wrapper.get('#source-name').setValue(values.name)
  if (values.url !== undefined) await wrapper.get('#source-url').setValue(values.url)
  if (values.interval !== undefined) {
    await wrapper.get('#source-fetchIntervalMinutes').setValue(values.interval)
  }
}

async function submit(wrapper: Wrapper) {
  await wrapper.get('form').trigger('submit')
  await flushPromises()
}

const writes = (calls: ApiCall[]) => calls.filter((c) => c.method !== 'GET')

describe('SourceFormView', () => {
  describe('등록 (/sources/new)', () => {
    it('POST로 등록하고 목록으로 돌아가 결과를 한 번 알려 준다', async () => {
      const calls = stubApi(({ method, path }) => {
        if (method === 'POST' && path === '/api/sources') {
          return jsonResponse(source(7, '경향'), 201)
        }
        if (method === 'GET' && path === '/api/sources') return jsonResponse([source(7, '경향')])
        throw new Error(`예상하지 못한 요청: ${method} ${path}`)
      })
      const { wrapper, router } = await mountApp('/sources/new')
      expect(wrapper.get('h2').text()).toBe('소스 추가')

      await fill(wrapper, { name: ' 경향 ', url: 'https://a.example/rss', interval: '60' })
      await submit(wrapper)

      expect(writes(calls)).toEqual([
        {
          method: 'POST',
          path: '/api/sources',
          body: {
            name: '경향',
            type: 'RSS',
            url: 'https://a.example/rss',
            fetchIntervalMinutes: 60,
          },
        },
      ])
      expect(router.currentRoute.value.name).toBe('sources')
      const flash = wrapper.get('.flash')
      expect(flash.text()).toContain("'경향' 소스를 등록했습니다.")
      expect(flash.attributes('role')).toBe('status')

      // 안내는 한 번만: 다른 화면에 갔다 오면 보이지 않는다.
      await router.push('/sources/new')
      await router.push('/sources')
      await flushPromises()
      expect(wrapper.find('.flash').exists()).toBe(false)
    })

    it('409(URL 중복)는 URL 칸에, 검증 오류는 해당 칸에 보여 주고 화면에 머문다', async () => {
      let status = 409
      stubApi(() =>
        status === 409
          ? problemResponse(409, '이미 등록된 URL: https://a.example/rss')
          : problemResponse(400, '입력값이 올바르지 않습니다', {
              errors: [{ field: 'fetchIntervalMinutes', message: '1440 이하여야 합니다' }],
            }),
      )
      const { wrapper, router } = await mountApp('/sources/new')
      await fill(wrapper, { name: '경향', url: 'https://a.example/rss' })

      await submit(wrapper)
      expect(wrapper.get('#source-url-error').text()).toBe('이미 등록된 URL: https://a.example/rss')
      expect(router.currentRoute.value.name).toBe('source-new')

      status = 400
      await submit(wrapper)
      expect(wrapper.find('#source-url-error').exists()).toBe(false)
      expect(wrapper.get('#source-fetchIntervalMinutes-error').text()).toBe('1440 이하여야 합니다')
      // 저장이 끝나면 다시 누를 수 있다.
      expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeUndefined()
    })

    it('서버에 닿지 못하면 폼 위쪽에 알리고 입력값은 그대로 둔다', async () => {
      stubApi(() => {
        throw new TypeError('Failed to fetch')
      })
      const { wrapper } = await mountApp('/sources/new')
      await fill(wrapper, { name: '경향', url: 'https://a.example/rss' })

      await submit(wrapper)

      expect(wrapper.get('.form-error').text()).toBe('서버에 연결할 수 없습니다.')
      expect((wrapper.get('#source-name').element as HTMLInputElement).value).toBe('경향')
    })
  })

  describe('HTML 소스', () => {
    const html = {
      itemSelector: 'ul.news > li',
      linkSelector: null,
      titleSelector: null,
      summarySelector: 'p.lead',
      publishedAtSelector: null,
      timeZone: 'Asia/Seoul',
    }

    it('등록: 유형을 HTML로 고르면 선택자 설정을 함께 보낸다', async () => {
      const calls = stubApi(({ method }) =>
        method === 'POST'
          ? jsonResponse(source(8, '사이트', true, { type: 'HTML', html }), 201)
          : jsonResponse([]),
      )
      const { wrapper, router } = await mountApp('/sources/new')

      await wrapper.get('#source-type').setValue('HTML')
      await fill(wrapper, { name: '사이트', url: 'https://a.example/news' })
      await wrapper.get('#source-html-itemSelector').setValue(' ul.news > li ')
      await wrapper.get('#source-html-summarySelector').setValue('p.lead')
      await wrapper.get('#source-html-timeZone').setValue('Asia/Seoul')
      await submit(wrapper)

      expect(writes(calls)).toEqual([
        {
          method: 'POST',
          path: '/api/sources',
          body: {
            name: '사이트',
            type: 'HTML',
            url: 'https://a.example/news',
            fetchIntervalMinutes: 30,
            html,
          },
        },
      ])
      expect(router.currentRoute.value.name).toBe('sources')
    })

    it('수정: 선택자를 하나 바꾸면 설정 전체를 PATCH로 보낸다', async () => {
      const original = source(4, '사이트', true, { type: 'HTML', html })
      const calls = stubApi(({ method, path }) => {
        if (method === 'GET' && path === '/api/sources/4') return jsonResponse(original)
        if (method === 'PATCH') return jsonResponse(original)
        return jsonResponse([original])
      })
      const { wrapper } = await mountApp('/sources/4/edit')

      await wrapper.get('#source-html-linkSelector').setValue('a.headline')
      await submit(wrapper)

      expect(writes(calls)).toEqual([
        {
          method: 'PATCH',
          path: '/api/sources/4',
          body: { html: { ...html, linkSelector: 'a.headline' } },
        },
      ])
    })

    it('선택자 서버 오류(html.itemSelector)는 그 칸에 보여 준다', async () => {
      stubApi(() =>
        problemResponse(400, '입력값이 올바르지 않습니다', {
          errors: [{ field: 'html.itemSelector', message: '올바른 CSS 선택자가 아닙니다' }],
        }),
      )
      const { wrapper } = await mountApp('/sources/new')
      await wrapper.get('#source-type').setValue('HTML')
      await fill(wrapper, { name: '사이트', url: 'https://a.example/news' })
      await wrapper.get('#source-html-itemSelector').setValue('ul >')

      await submit(wrapper)

      expect(wrapper.get('#source-html-itemSelector-error').text()).toBe(
        '올바른 CSS 선택자가 아닙니다',
      )
    })
  })

  describe('수정 (/sources/:id/edit)', () => {
    const original = source(3, '경향', true, { url: 'https://a.example/rss' })

    it('불러온 값을 채우고, 바뀐 필드만 PATCH로 보낸다', async () => {
      const calls = stubApi(({ method, path }) => {
        if (method === 'GET' && path === '/api/sources/3') return jsonResponse(original)
        if (method === 'PATCH') return jsonResponse({ ...original, name: '경향신문' })
        return jsonResponse([original])
      })
      const { wrapper, router } = await mountApp('/sources/3/edit')
      expect(wrapper.get('h2').text()).toBe('소스 수정')
      expect((wrapper.get('#source-name').element as HTMLInputElement).value).toBe('경향')
      expect((wrapper.get('#source-url').element as HTMLInputElement).value).toBe(
        'https://a.example/rss',
      )

      await fill(wrapper, { name: '경향신문' })
      await submit(wrapper)

      expect(writes(calls)).toEqual([
        { method: 'PATCH', path: '/api/sources/3', body: { name: '경향신문' } },
      ])
      expect(router.currentRoute.value.name).toBe('sources')
      expect(wrapper.get('.flash').text()).toBe("'경향신문' 소스를 저장했습니다.")
    })

    it.each(['/sources/abc/edit', '/sources/0/edit'])(
      '주소의 id가 잘못되면(%s) 요청 없이 "찾을 수 없습니다"',
      async (path) => {
        const calls = stubApi(() => jsonResponse([]))
        const { wrapper } = await mountApp(path)

        expect(wrapper.text()).toContain('소스를 찾을 수 없습니다.')
        expect(calls).toEqual([])
        expect(wrapper.find('form').exists()).toBe(false)
      },
    )

    it('서버에 없는 소스(404)면 "찾을 수 없습니다"', async () => {
      stubApi(() => problemResponse(404, '소스를 찾을 수 없음: id=9'))
      const { wrapper } = await mountApp('/sources/9/edit')

      expect(wrapper.text()).toContain('소스를 찾을 수 없습니다.')
      expect(wrapper.find('form').exists()).toBe(false)
    })

    it('불러오지 못하면 오류와 다시 시도 버튼을 보여 준다', async () => {
      let fail = true
      stubApi(() => (fail ? problemResponse(500, '서버 오류') : jsonResponse(original)))
      const { wrapper } = await mountApp('/sources/3/edit')
      expect(wrapper.get('[role="alert"]').text()).toContain('서버 오류')

      fail = false
      await wrapper.get('[role="alert"] button').trigger('click')
      await flushPromises()

      expect((wrapper.get('#source-name').element as HTMLInputElement).value).toBe('경향')
    })
  })

  it('목록의 "소스 추가"와 각 행의 "수정"으로 들어간다', async () => {
    stubApi(({ path }) =>
      path === '/api/sources' ? jsonResponse([source(3, '경향')]) : jsonResponse(source(3, '경향')),
    )
    const { wrapper, router } = await mountApp('/sources')

    await wrapper.get('a[aria-label="경향 수정"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/sources/3/edit')

    await wrapper
      .findAll('a')
      .find((a) => a.text() === '소스 목록으로')!
      .trigger('click')
    await flushPromises()
    await wrapper
      .findAll('a')
      .find((a) => a.text() === '소스 추가')!
      .trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/sources/new')
    // 하위 화면에서도 상단 메뉴의 "소스 관리"가 활성으로 보인다.
    const nav = wrapper.findAll('nav a').find((a) => a.text() === '소스 관리')!
    expect(nav.classes()).toContain('router-link-active')
  })
})
