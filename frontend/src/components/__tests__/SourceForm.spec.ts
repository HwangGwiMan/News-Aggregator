import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount, RouterLinkStub, type VueWrapper } from '@vue/test-utils'
import SourceForm from '../SourceForm.vue'
import { NO_FORM_ERRORS, initialFormValues, type SourceFormErrors } from '@/utils/sourceForm'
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
    it('유형은 RSS만 고를 수 있고, 주기 기본값은 30분이다', () => {
      const w = mountForm()

      const options = w.findAll('#source-type option')
      expect(
        options.map((o) => [o.attributes('value'), o.attributes('disabled') !== undefined]),
      ).toEqual([
        ['RSS', false],
        ['HTML', true],
        ['API', true],
      ])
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
        [{ name: '경향', type: 'RSS', url: 'https://a.example/rss', fetchIntervalMinutes: 90 }],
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

    it('HTML 소스면 선택자 설정은 다음 단계에서 추가된다고 알린다', () => {
      const w = mountForm({
        mode: 'edit',
        initial: { ...initialFormValues(source(1, '사이트')), type: 'HTML' },
      })

      expect(w.text()).toContain('선택자 설정은 다음 단계에서')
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
      expect(url.attributes('aria-describedby')).toBe('source-url-error')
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
