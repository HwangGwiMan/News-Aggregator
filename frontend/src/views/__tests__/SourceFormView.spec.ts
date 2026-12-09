import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  controllableFetch,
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

  describe('라벨', () => {
    async function addLabel(wrapper: Wrapper, label: string) {
      await wrapper.get('#source-labels').setValue(label)
      await wrapper.get('#source-labels').trigger('keydown', { key: 'Enter' })
    }

    it('등록: 붙인 라벨을 함께 보내고, 이미 있는 라벨을 제안한다', async () => {
      const calls = stubApi(
        ({ method }) =>
          method === 'POST' ? jsonResponse(source(7, '경향'), 201) : jsonResponse([]),
        {
          labels: () =>
            jsonResponse([
              { name: 'AI', sourceCount: 2 },
              { name: '경제', sourceCount: 1 },
            ]),
        },
      )
      const { wrapper } = await mountApp('/sources/new')
      expect(
        wrapper.findAll('#source-labels-suggestions option').map((o) => o.attributes('value')),
      ).toEqual(['AI', '경제'])

      await fill(wrapper, { name: '경향', url: 'https://a.example/rss' })
      await addLabel(wrapper, '경제')
      await addLabel(wrapper, '국제 ')
      await submit(wrapper)

      expect(writes(calls)[0]!.body).toMatchObject({ labels: ['경제', '국제'] })
    })

    it('붙이지 않은 글자가 라벨 칸에 남아 있으면 보내지 않는다', async () => {
      const calls = stubApi(() => jsonResponse(source(7, '경향'), 201))
      const { wrapper } = await mountApp('/sources/new')
      await fill(wrapper, { name: '경향', url: 'https://a.example/rss' })
      await wrapper.get('#source-labels').setValue('AI')

      await submit(wrapper)

      expect(writes(calls)).toEqual([])
    })

    it('수정: 라벨만 바꾸면 라벨 목록 전체만 보내고, 모두 빼면 []를 보낸다', async () => {
      const original = source(3, '경향', true, { labels: ['AI', '경제'] })
      const calls = stubApi(({ method, path }) => {
        if (method === 'PATCH') return jsonResponse(original)
        return path === '/api/sources/3' ? jsonResponse(original) : jsonResponse([original])
      })
      const { wrapper } = await mountApp('/sources/3/edit')
      expect(wrapper.findAll('.chip span').map((c) => c.text())).toEqual(['AI', '경제'])
      // 라벨은 수집 설정이 아니라 "수집 기록 초기화" 안내가 없다
      const save = () => wrapper.findAll('button').find((b) => b.text() === '저장')!

      await wrapper.get('button[aria-label="AI 라벨 빼기"]').trigger('click')
      expect(save().attributes('disabled')).toBeUndefined()
      expect(wrapper.text()).not.toContain('수집 기록')
      await wrapper.get('button[aria-label="경제 라벨 빼기"]').trigger('click')
      await submit(wrapper)

      expect(writes(calls)).toEqual([
        { method: 'PATCH', path: '/api/sources/3', body: { labels: [] } },
      ])
    })

    it('수정: 뺐다가 다시 붙여 처음과 같아지면 바뀐 것이 없다', async () => {
      const original = source(3, '경향', true, { labels: ['AI'] })
      stubApi(({ path }) =>
        path === '/api/sources/3' ? jsonResponse(original) : jsonResponse([original]),
      )
      const { wrapper } = await mountApp('/sources/3/edit')

      await wrapper.get('button[aria-label="AI 라벨 빼기"]').trigger('click')
      await addLabel(wrapper, 'AI')

      expect(wrapper.text()).toContain('바뀐 내용이 없습니다.')
    })

    it('서버의 labels 오류는 라벨 칸 아래에 보여 주고 그 칸으로 포커스를 옮긴다', async () => {
      stubApi(() =>
        problemResponse(400, '입력값이 올바르지 않습니다', {
          errors: [{ field: 'labels', message: '라벨은 소스당 10개까지 붙일 수 있습니다 (11개)' }],
        }),
      )
      const { wrapper } = await mountApp('/sources/new', { attachToDocument: true })
      await fill(wrapper, { name: '경향', url: 'https://a.example/rss' })
      await addLabel(wrapper, 'AI')
      await submit(wrapper)

      expect(wrapper.get('#source-labels-error').text()).toBe(
        '라벨은 소스당 10개까지 붙일 수 있습니다 (11개)',
      )
      expect(document.activeElement?.id).toBe('source-labels')

      // 라벨을 고치면 그 오류만 지운다
      await wrapper.get('button[aria-label="AI 라벨 빼기"]').trigger('click')
      expect(wrapper.find('#source-labels-error').exists()).toBe(false)
      wrapper.unmount()
    })

    it('라벨 목록을 불러오지 못해도 라벨을 붙여 등록할 수 있다', async () => {
      const calls = stubApi(
        ({ method }) =>
          method === 'POST' ? jsonResponse(source(7, '경향'), 201) : jsonResponse([]),
        { labels: () => problemResponse(500, '서버 오류') },
      )
      const { wrapper } = await mountApp('/sources/new')
      await fill(wrapper, { name: '경향', url: 'https://a.example/rss' })
      await addLabel(wrapper, 'AI')
      await submit(wrapper)

      expect(wrapper.find('[role="alert"]').exists()).toBe(false)
      expect(writes(calls)[0]!.body).toMatchObject({ labels: ['AI'] })
    })
  })

  describe('선택자 미리보기', () => {
    const PREVIEW = '/api/sources/html-preview'
    const previewButton = (wrapper: Wrapper) =>
      wrapper.get('button[aria-describedby="source-preview-hint"]')
    const status = (wrapper: Wrapper) => wrapper.get('.preview-status')

    function previewResult(overrides: object = {}) {
      return {
        finalUrl: null,
        matchedCount: 3,
        maxItems: 200,
        articleCount: 2,
        articles: [
          {
            position: 1,
            title: '첫 기사',
            url: 'https://a.example/1',
            summary: '요약',
            publishedAt: '2026-12-04T01:00:00Z',
          },
          {
            position: 2,
            title: '둘째 기사',
            url: 'https://a.example/2',
            summary: null,
            publishedAt: null,
          },
        ],
        skippedCount: 1,
        skipped: [{ position: 3, url: null, reason: 'URL 오류 (비어 있음)' }],
        ...overrides,
      }
    }

    /** 등록 화면을 열고 유형을 HTML로 바꾼다. 이름·주기는 채우지 않는다 */
    async function openHtmlForm() {
      const { wrapper, router } = await mountApp('/sources/new', { attachToDocument: true })
      await wrapper.get('#source-type').setValue('HTML')
      return { wrapper, router }
    }

    it('이름 없이도 주소·선택자로 미리보고, 결과를 폼 아래에 보여 준다 (저장하지 않음)', async () => {
      const { fetch, requests } = controllableFetch()
      vi.stubGlobal('fetch', fetch)
      const { wrapper, router } = await openHtmlForm()
      await fill(wrapper, { url: ' https://a.example/news ' })
      await wrapper.get('#source-html-itemSelector').setValue(' ul.news > li ')
      await wrapper.get('#source-html-titleSelector').setValue(' ')

      await previewButton(wrapper).trigger('click')
      await flushPromises()

      const previews = requests.filter((r) => r.url === PREVIEW)
      expect(previews.map(({ method, url, body }) => ({ method, url, body }))).toEqual([
        {
          method: 'POST',
          url: PREVIEW,
          body: {
            url: 'https://a.example/news',
            html: {
              itemSelector: 'ul.news > li',
              linkSelector: null,
              titleSelector: null,
              summarySelector: null,
              publishedAtSelector: null,
              timeZone: null,
            },
          },
        },
      ])
      // 기다리는 동안: 버튼을 막고 안내 영역에 진행 중임을 알린다
      expect(previewButton(wrapper).text()).toBe('미리보는 중…')
      expect(previewButton(wrapper).attributes('disabled')).toBeDefined()
      expect(status(wrapper).attributes('aria-live')).toBe('polite')
      expect(status(wrapper).text()).toBe('미리보는 중…')

      previews[0]!.respond(jsonResponse(previewResult()))
      await flushPromises()

      expect(previewButton(wrapper).text()).toBe('미리보기')
      expect(previewButton(wrapper).attributes('disabled')).toBeUndefined()
      expect(status(wrapper).text()).toBe(
        '미리보기 결과: 맞은 요소 3개, 저장될 기사 2개, 건너뛸 기사 1개',
      )
      expect(wrapper.findAll('.articles .title').map((a) => a.text())).toEqual([
        '첫 기사',
        '둘째 기사',
      ])
      expect(wrapper.get('.skipped li').text()).toContain('URL 오류 (비어 있음)')
      // 미리보기는 폼을 보내지 않는다 (등록 요청 없음, 화면 그대로)
      expect(router.currentRoute.value.fullPath).toBe('/sources/new')
      wrapper.unmount()
    })

    it('주소나 기사 요소가 비었으면 보내지 않는다', async () => {
      const calls = stubApi(() => jsonResponse(previewResult()))
      const { wrapper } = await openHtmlForm()

      await previewButton(wrapper).trigger('click')
      await fill(wrapper, { url: 'https://a.example/news' })
      await previewButton(wrapper).trigger('click')
      await wrapper.get('#source-html-itemSelector').setValue('   ')
      await previewButton(wrapper).trigger('click')
      await flushPromises()

      expect(calls.filter((c) => c.path === PREVIEW)).toEqual([])
      wrapper.unmount()
    })

    it('400(검증)은 해당 칸 아래에 보여 주고 그 칸으로 포커스를 옮긴다', async () => {
      stubApi(() =>
        problemResponse(400, '입력값이 올바르지 않습니다', {
          errors: [{ field: 'html.itemSelector', message: '올바른 CSS 선택자가 아닙니다' }],
        }),
      )
      const { wrapper } = await openHtmlForm()
      await fill(wrapper, { url: 'https://a.example/news' })
      await wrapper.get('#source-html-itemSelector').setValue('ul >')

      await previewButton(wrapper).trigger('click')
      await flushPromises()

      expect(wrapper.get('#source-html-itemSelector-error').text()).toBe(
        '올바른 CSS 선택자가 아닙니다',
      )
      expect(document.activeElement?.id).toBe('source-html-itemSelector')
      expect(wrapper.get('.selector-preview [role="alert"]').text()).toBe('입력값을 확인해 주세요.')
      wrapper.unmount()
    })

    it('422는 입력을 고치라고, 본문 있는 502는 상대 사이트 문제라고 서버 문구와 함께 알린다', async () => {
      let response = () => problemResponse(422, '기사 선택자에 맞는 요소가 없음 (ul.news > li)')
      stubApi(() => response())
      const { wrapper } = await openHtmlForm()
      await fill(wrapper, { url: 'https://a.example/news' })
      await wrapper.get('#source-html-itemSelector').setValue('ul.news > li')

      await previewButton(wrapper).trigger('click')
      await flushPromises()
      let alert = wrapper.get('.selector-preview [role="alert"]')
      expect(alert.text()).toContain('주소나 선택자를 확인해 주세요.')
      expect(alert.get('.detail').text()).toBe('기사 선택자에 맞는 요소가 없음 (ul.news > li)')
      expect(wrapper.find('.preview-result').exists()).toBe(false)

      response = () => problemResponse(502, '가져오기 실패 [https://a.example/news]: HTTP 404')
      await previewButton(wrapper).trigger('click')
      await flushPromises()
      alert = wrapper.get('.selector-preview [role="alert"]')
      expect(alert.text()).toContain('상대 사이트에서 페이지를 받지 못했습니다')
      expect(alert.get('.detail').text()).toBe('가져오기 실패 [https://a.example/news]: HTTP 404')

      // 본문 없는 502는 앞단 프록시가 우리 서버에 닿지 못한 것
      response = () => new Response(null, { status: 502 })
      await previewButton(wrapper).trigger('click')
      await flushPromises()
      alert = wrapper.get('.selector-preview [role="alert"]')
      expect(alert.text()).toContain('서버에 연결할 수 없습니다')
      expect(alert.text()).not.toContain('상대 사이트')
      wrapper.unmount()
    })

    it('미리본 뒤 주소나 선택자를 고치면 결과는 두고 다시 미리보라고 알린다', async () => {
      stubApi(() => jsonResponse(previewResult()))
      const { wrapper } = await openHtmlForm()
      await fill(wrapper, { url: 'https://a.example/news' })
      await wrapper.get('#source-html-itemSelector').setValue('li')
      await previewButton(wrapper).trigger('click')
      await flushPromises()
      expect(status(wrapper).text()).not.toContain('바뀌었습니다')

      // 공백만 다르면 같은 입력이다
      await wrapper.get('#source-html-itemSelector').setValue(' li ')
      expect(status(wrapper).text()).not.toContain('바뀌었습니다')
      // 미리보기와 상관없는 칸(이름)도 마찬가지
      await fill(wrapper, { name: '사이트' })
      expect(status(wrapper).text()).not.toContain('바뀌었습니다')

      await wrapper.get('#source-html-summarySelector').setValue('p')
      expect(status(wrapper).text()).toContain('미리본 뒤 주소나 선택자가 바뀌었습니다')
      expect(wrapper.find('.preview-result').exists()).toBe(true)

      await wrapper.get('#source-html-summarySelector').setValue('')
      expect(status(wrapper).text()).not.toContain('바뀌었습니다')
      wrapper.unmount()
    })

    it('리다이렉트됐으면 "이 주소로 바꾸기"로 주소 칸을 최종 주소로 바꾼다', async () => {
      const created = source(9, '사이트', true, { type: 'HTML' })
      const calls = stubApi(({ method, path }) => {
        if (path === PREVIEW) {
          return jsonResponse(previewResult({ finalUrl: 'https://www.a.example/news' }))
        }
        // 등록하면 목록 화면으로 간다
        return method === 'POST' ? jsonResponse(created, 201) : jsonResponse([created])
      })
      const { wrapper } = await openHtmlForm()
      await fill(wrapper, { name: '사이트', url: 'http://a.example/news' })
      await wrapper.get('#source-html-itemSelector').setValue('li')
      await previewButton(wrapper).trigger('click')
      await flushPromises()

      const button = wrapper.findAll('button').find((b) => b.text() === '이 주소로 바꾸기')!
      await button.trigger('click')

      const url = wrapper.get('#source-url').element as HTMLInputElement
      expect(url.value).toBe('https://www.a.example/news')
      expect(document.activeElement).toBe(url)
      // 결과는 이미 그 주소에서 받은 것이라 "바뀌었다"고 하지 않고, 이동 안내는 사라진다
      expect(status(wrapper).text()).not.toContain('바뀌었습니다')
      expect(wrapper.text()).not.toContain('이 주소로 바꾸기')

      // 등록은 사용자가 따로 한다
      expect(calls.filter((c) => c.path === '/api/sources')).toEqual([])
      await submit(wrapper)
      expect(writes(calls)[writes(calls).length - 1]).toMatchObject({
        path: '/api/sources',
        body: { url: 'https://www.a.example/news' },
      })
      wrapper.unmount()
    })

    it('수정 화면에서도 저장된 설정을 그대로 미리볼 수 있다', async () => {
      const html = {
        itemSelector: 'article',
        linkSelector: 'h2 a',
        titleSelector: null,
        summarySelector: null,
        publishedAtSelector: null,
        timeZone: null,
      }
      const original = source(5, '사이트', true, {
        type: 'HTML',
        url: 'https://a.example/list',
        html,
      })
      const calls = stubApi(({ method }) =>
        method === 'POST' ? jsonResponse(previewResult()) : jsonResponse(original),
      )
      const { wrapper } = await mountApp('/sources/5/edit')

      await previewButton(wrapper).trigger('click')
      await flushPromises()

      expect(writes(calls)).toEqual([
        { method: 'POST', path: PREVIEW, body: { url: 'https://a.example/list', html } },
      ])
      expect(wrapper.find('.preview-result').exists()).toBe(true)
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

    it('한글 도메인 주소는 한글로 채우고, 손대지 않으면 바뀐 것으로 보지 않는다', async () => {
      const korean = source(4, '한글', true, { url: 'https://xn--bj0bj06e.kr/rss' })
      const calls = stubApi(({ method, path }) => {
        if (method === 'GET' && path === '/api/sources/4') return jsonResponse(korean)
        if (method === 'PATCH') return jsonResponse({ ...korean, name: '한글 뉴스' })
        return jsonResponse([korean])
      })
      const { wrapper } = await mountApp('/sources/4/edit')
      expect((wrapper.get('#source-url').element as HTMLInputElement).value).toBe(
        'https://한글.kr/rss',
      )
      // 바뀐 것이 없으니 "수집 기록 초기화" 안내도 없고 저장할 수도 없다
      expect(wrapper.find('#source-url-warning').exists()).toBe(false)
      expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()

      await fill(wrapper, { name: '한글 뉴스' })
      await submit(wrapper)

      expect(writes(calls)).toEqual([
        { method: 'PATCH', path: '/api/sources/4', body: { name: '한글 뉴스' } },
      ])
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
