import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount, RouterLinkStub, type VueWrapper } from '@vue/test-utils'
import SourceForm from '../SourceForm.vue'
import { NO_FORM_ERRORS, initialFormValues, type SourceFormErrors } from '@/utils/sourceForm'
import { emptyHtmlFormValues } from '@/utils/htmlSelectors'
import { source } from '@/__tests__/support'

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
})

function mountForm(
  options: {
    mode?: 'create' | 'edit'
    initial?: ReturnType<typeof initialFormValues>
    errors?: SourceFormErrors
    submitting?: boolean
  } = {},
) {
  const mode = options.mode ?? 'create'
  wrapper = mount(SourceForm, {
    props: {
      mode,
      initial:
        options.initial ??
        (mode === 'create' ? initialFormValues() : initialFormValues(source(1, '경향'))),
      errors: options.errors ?? NO_FORM_ERRORS,
      submitting: options.submitting ?? false,
    },
    global: { stubs: { RouterLink: RouterLinkStub } },
    // 포커스 이동을 확인하려면 문서에 붙어 있어야 한다.
    attachTo: document.body,
  })
  return wrapper
}

const submitButton = (w: VueWrapper) => w.get('button[type="submit"]')

describe('SourceForm', () => {
  describe('등록', () => {
    it('유형은 RSS와 HTML을 고를 수 있고(API는 준비 중), 주기 기본값은 30분이다', () => {
      const w = mountForm()

      const options = w.findAll('#source-type option')
      expect(
        options.map((o) => [o.attributes('value'), o.attributes('disabled') !== undefined]),
      ).toEqual([
        ['RSS', false],
        ['HTML', false],
        ['API', true],
      ])
      expect(w.find('fieldset').exists()).toBe(false)
      expect((w.get('#source-fetchIntervalMinutes').element as HTMLInputElement).value).toBe('30')
      expect(w.get('.preview').text()).toBe('= 30분')
      expect(submitButton(w).text()).toBe('등록')
    })

    it('입력한 값을 공백을 지워 보낸다', async () => {
      const w = mountForm()

      await w.get('#source-name').setValue('  경향 ')
      await w.get('#source-url').setValue(' https://a.example/rss ')
      await w.get('#source-fetchIntervalMinutes').setValue('90')
      expect(w.get('.preview').text()).toBe('= 1시간 30분')
      await w.get('form').trigger('submit')

      expect(w.emitted('submit')).toEqual([
        [
          {
            name: '경향',
            type: 'RSS',
            url: 'https://a.example/rss',
            fetchIntervalMinutes: 90,
            labels: [],
            html: emptyHtmlFormValues(),
          },
        ],
      ])
    })

    it('공백만 있는 이름, http/https가 아닌 주소, 범위 밖 주기는 보내지 않는다', async () => {
      const w = mountForm()
      await w.get('#source-url').setValue('https://a.example/rss')

      await w.get('#source-name').setValue('   ')
      await w.get('form').trigger('submit')
      expect((w.get('#source-name').element as HTMLInputElement).validationMessage).toBe(
        '공백만으로 된 이름은 쓸 수 없습니다',
      )

      await w.get('#source-name').setValue('경향')
      await w.get('#source-url').setValue('ftp://a.example/rss')
      await w.get('form').trigger('submit')

      await w.get('#source-url').setValue('https://a.example/rss')
      await w.get('#source-fetchIntervalMinutes').setValue('3')
      await w.get('form').trigger('submit')

      expect(w.emitted('submit')).toBeUndefined()
    })
  })

  describe('수정', () => {
    it('유형은 글자로만 보여 주고, 바뀐 것이 없으면 저장할 수 없다', async () => {
      const w = mountForm({ mode: 'edit' })

      expect(w.find('#source-type').exists()).toBe(false)
      expect(w.text()).toContain('유형은 바꿀 수 없습니다.')
      expect(submitButton(w).attributes('disabled')).toBeDefined()
      expect(w.text()).toContain('바뀐 내용이 없습니다.')

      await w.get('#source-name').setValue('경향신문')
      expect(submitButton(w).attributes('disabled')).toBeUndefined()
      expect(submitButton(w).text()).toBe('저장')
    })

    it('주소를 바꾸면 수집 기록이 초기화된다고 알린다', async () => {
      const w = mountForm({ mode: 'edit' })
      expect(w.find('#source-url-warning').exists()).toBe(false)

      await w.get('#source-url').setValue('https://new.example/rss')

      expect(w.get('#source-url-warning').text()).toContain('수집 기록')
      expect(w.get('#source-url').attributes('aria-describedby')).toContain('source-url-warning')
    })
  })

  describe('HTML 선택자', () => {
    it('유형을 HTML로 고르면 선택자 칸이 나타나고, 기사 요소만 필수다', async () => {
      const w = mountForm()

      await w.get('#source-type').setValue('HTML')

      expect(w.get('fieldset legend').text()).toBe('HTML 선택자')
      expect(w.get('label[for="source-url"]').text()).toContain('목록 페이지')
      const required = w
        .findAll('fieldset input')
        .filter((input) => input.attributes('required') !== undefined)
        .map((input) => input.attributes('id'))
      expect(required).toEqual(['source-html-itemSelector'])
      expect(w.get('#source-html-itemSelector').attributes('maxlength')).toBe('500')
      expect(w.get('#source-html-itemSelector').attributes('aria-describedby')).toBe(
        'source-html-itemSelector-hint',
      )
      // 시간대는 추천 목록(datalist)을 붙인 글자 칸이다. 목록에 없는 값도 넣을 수 있다.
      expect(w.get('#source-html-timeZone').attributes('list')).toBe('source-timezones')
      expect(w.find('#source-timezones option[value="Asia/Seoul"]').exists()).toBe(true)
    })

    it('기사 요소가 비었거나 공백뿐이면 보내지 않는다', async () => {
      const w = mountForm()
      await w.get('#source-type').setValue('HTML')
      await w.get('#source-name').setValue('사이트')
      await w.get('#source-url').setValue('https://a.example/news')

      await w.get('form').trigger('submit')
      await w.get('#source-html-itemSelector').setValue('   ')
      await w.get('form').trigger('submit')

      expect(w.emitted('submit')).toBeUndefined()
      expect(
        (w.get('#source-html-itemSelector').element as HTMLInputElement).validationMessage,
      ).toBe('공백만으로 된 선택자는 쓸 수 없습니다')
    })

    it('입력한 선택자를 함께 보낸다', async () => {
      const w = mountForm()
      await w.get('#source-type').setValue('HTML')
      await w.get('#source-name').setValue('사이트')
      await w.get('#source-url').setValue('https://a.example/news')
      await w.get('#source-html-itemSelector').setValue('ul.news > li')
      await w.get('#source-html-timeZone').setValue('Asia/Seoul')

      await w.get('form').trigger('submit')

      const [values] = w.emitted<[{ type: string; html: Record<string, string> }]>('submit')![0]!
      expect(values.type).toBe('HTML')
      expect(values.html.itemSelector).toBe('ul.news > li')
      expect(values.html.timeZone).toBe('Asia/Seoul')
    })

    it('RSS로 되돌리면 선택자 칸을 숨기고 검증하지 않는다', async () => {
      const w = mountForm()
      await w.get('#source-type').setValue('HTML')
      await w.get('#source-type').setValue('RSS')
      await w.get('#source-name').setValue('피드')
      await w.get('#source-url').setValue('https://a.example/rss')

      await w.get('form').trigger('submit')

      expect(w.find('fieldset').exists()).toBe(false)
      expect(w.emitted('submit')).toHaveLength(1)
    })

    it('HTML 소스를 수정할 때는 지금 선택자를 채우고, 바꾸면 수집 기록이 초기화된다고 알린다', async () => {
      const original = source(2, '사이트', true, {
        type: 'HTML',
        html: {
          itemSelector: 'li.item',
          linkSelector: null,
          titleSelector: null,
          summarySelector: null,
          publishedAtSelector: null,
          timeZone: 'UTC',
        },
      })
      const w = mountForm({ mode: 'edit', initial: initialFormValues(original) })

      expect((w.get('#source-html-itemSelector').element as HTMLInputElement).value).toBe('li.item')
      expect(submitButton(w).attributes('disabled')).toBeDefined()

      // 공백만 바꾸면 바뀐 것이 아니다.
      await w.get('#source-html-itemSelector').setValue(' li.item ')
      expect(w.find('#source-html-warning').exists()).toBe(false)
      expect(submitButton(w).attributes('disabled')).toBeDefined()

      await w.get('#source-html-itemSelector').setValue('li.article')
      expect(w.get('#source-html-warning').text()).toContain('수집 기록')
      expect(submitButton(w).attributes('disabled')).toBeUndefined()
    })

    it('선택자 서버 오류는 그 칸에 보여 주고 포커스를 옮긴다', async () => {
      const w = mountForm()
      await w.get('#source-type').setValue('HTML')

      await w.setProps({
        errors: {
          fields: { 'html.itemSelector': '올바른 CSS 선택자가 아닙니다' },
          message: '입력값을 확인해 주세요.',
        },
      })
      await flushPromises()

      const input = w.get('#source-html-itemSelector')
      expect(input.attributes('aria-invalid')).toBe('true')
      expect(input.attributes('aria-describedby')).toBe(
        'source-html-itemSelector-hint source-html-itemSelector-error',
      )
      expect(w.get('#source-html-itemSelector-error').text()).toBe('올바른 CSS 선택자가 아닙니다')
      expect(document.activeElement).toBe(input.element)
    })
  })

  describe('서버 오류', () => {
    const errors: SourceFormErrors = {
      fields: { url: '이미 등록된 URL: https://a.example/rss', name: '비어 있을 수 없습니다' },
      message: '입력값을 확인해 주세요.',
    }

    it('칸 아래에 보여 주고 칸과 연결하며, 첫 번째 틀린 칸으로 포커스를 옮긴다', async () => {
      const w = mountForm()

      await w.setProps({ errors })
      await flushPromises()

      expect(w.get('[role="alert"]').text()).toBe('입력값을 확인해 주세요.')
      const url = w.get('#source-url')
      expect(url.attributes('aria-invalid')).toBe('true')
      // 등록(RSS)에서는 피드 찾기 안내도 함께 연결된다
      expect(url.attributes('aria-describedby')).toBe('source-discovery-hint source-url-error')
      expect(w.get('#source-url-error').text()).toBe('이미 등록된 URL: https://a.example/rss')
      // 폼 순서상 이름이 먼저다.
      expect(document.activeElement).toBe(w.get('#source-name').element)
    })

    it('그 칸을 고치면 그 칸의 오류만 지운다', async () => {
      const w = mountForm()
      await w.setProps({ errors })

      await w.get('#source-url').setValue('https://b.example/rss')

      expect(w.find('#source-url-error').exists()).toBe(false)
      expect(w.get('#source-url').attributes('aria-invalid')).toBeUndefined()
      expect(w.find('#source-name-error').exists()).toBe(true)
    })
  })

  it('저장 중에는 버튼을 막고 진행 중임을 보여 준다', () => {
    const w = mountForm({ submitting: true })

    expect(submitButton(w).text()).toBe('저장 중…')
    expect(submitButton(w).attributes('disabled')).toBeDefined()
  })
})
