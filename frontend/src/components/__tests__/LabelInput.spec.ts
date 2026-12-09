import { afterEach, describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import LabelInput from '../LabelInput.vue'

afterEach(() => {
  document.body.innerHTML = ''
})

function mountInput(
  options: { labels?: string[]; suggestions?: string[]; serverError?: string } = {},
) {
  const wrapper = mount(LabelInput, {
    props: {
      id: 'labels',
      modelValue: options.labels ?? [],
      'onUpdate:modelValue': (value: string[]) => wrapper.setProps({ modelValue: value }),
      suggestions: options.suggestions,
      serverError: options.serverError,
    },
    attachTo: document.body,
  })
  return wrapper
}

type Wrapper = ReturnType<typeof mountInput>
const input = (w: Wrapper) => w.get('input')
const chips = (w: Wrapper) => w.findAll('.chip span').map((c) => c.text())
const status = (w: Wrapper) => w.get('[aria-live="polite"]').text()

async function type(w: Wrapper, text: string) {
  await input(w).setValue(text)
}

async function pressEnter(w: Wrapper, init: KeyboardEventInit = {}) {
  await input(w).trigger('keydown', { key: 'Enter', ...init })
}

describe('LabelInput', () => {
  it('Enter로 정리한 라벨을 붙이고, 칸을 비우고, 화면 낭독기에 알린다', async () => {
    const w = mountInput()
    await type(w, '  경제　뉴스 ')
    await pressEnter(w)

    expect(chips(w)).toEqual(['경제 뉴스'])
    expect(w.emitted('update:modelValue')).toEqual([[['경제 뉴스']]])
    expect(w.emitted('edit')).toHaveLength(1)
    expect((input(w).element as HTMLInputElement).value).toBe('')
    expect(status(w)).toBe("'경제 뉴스' 라벨을 붙였습니다.")
    w.unmount()
  })

  it('"추가" 버튼으로도 붙인다. 칸이 비었으면 버튼을 막는다', async () => {
    const w = mountInput()
    const button = w.findAll('button').find((b) => b.text() === '추가')!
    expect(button.attributes('disabled')).toBeDefined()

    await type(w, 'AI')
    expect(button.attributes('disabled')).toBeUndefined()
    await button.trigger('click')
    expect(chips(w)).toEqual(['AI'])
    w.unmount()
  })

  it('Enter는 폼을 보내지 않는다 (기본 동작을 막음)', async () => {
    const w = mountInput()
    await type(w, 'AI')
    const event = new KeyboardEvent('keydown', { key: 'Enter', cancelable: true })
    input(w).element.dispatchEvent(event)
    expect(event.defaultPrevented).toBe(true)
    w.unmount()
  })

  it('한글 조합 중에 누른 Enter는 건너뛴다 (글자를 확정하는 키)', async () => {
    const w = mountInput()
    await type(w, '경제')
    await pressEnter(w, { isComposing: true })
    expect(chips(w)).toEqual([])
    await pressEnter(w)
    expect(chips(w)).toEqual(['경제'])
    w.unmount()
  })

  it('규칙에 맞지 않으면 붙이지 않고 칸 아래에 이유를 보여 준다. 고치기 시작하면 지운다', async () => {
    const w = mountInput()
    await type(w, '가'.repeat(31))
    await pressEnter(w)

    expect(chips(w)).toEqual([])
    expect(w.get('#labels-local-error').text()).toBe('라벨은 30자까지 쓸 수 있습니다. (지금 31자)')
    expect(input(w).attributes('aria-invalid')).toBe('true')
    expect(input(w).attributes('aria-describedby')).toContain('labels-local-error')

    await type(w, '가')
    expect(w.find('#labels-local-error').exists()).toBe(false)
    w.unmount()
  })

  it('이미 붙은 이름이면 다시 붙이지 않고 알린다', async () => {
    const w = mountInput({ labels: ['AI'] })
    await type(w, ' AI ')
    await pressEnter(w)
    expect(chips(w)).toEqual(['AI'])
    expect(w.emitted('update:modelValue')).toBeUndefined()
    expect(status(w)).toBe("'AI' 라벨은 이미 붙어 있습니다.")
    w.unmount()
  })

  it('10개가 되면 입력을 막고 안내한다', async () => {
    const w = mountInput({ labels: Array.from({ length: 9 }, (_, i) => `라벨${i}`) })
    expect(input(w).attributes('disabled')).toBeUndefined()
    await type(w, '열 번째')
    await pressEnter(w)

    expect(chips(w)).toHaveLength(10)
    expect(input(w).attributes('disabled')).toBeDefined()
    expect(w.get('#labels-hint').text()).toBe('라벨은 10개까지 붙일 수 있습니다.')
    w.unmount()
  })

  it('칩의 빼기 버튼으로 빼고, 포커스를 입력 칸으로 옮긴다', async () => {
    const w = mountInput({ labels: ['AI', '경제'] })
    const remove = w.get('button[aria-label="AI 라벨 빼기"]')
    await remove.trigger('click')

    expect(chips(w)).toEqual(['경제'])
    expect(w.emitted('edit')).toHaveLength(1)
    expect(document.activeElement).toBe(input(w).element)
    expect(status(w)).toBe("'AI' 라벨을 뺐습니다.")
    w.unmount()
  })

  it('이미 있는 라벨을 제안하고(붙인 것은 빼고), 대소문자만 다르면 알려 그 이름으로 붙일 수 있게 한다', async () => {
    const w = mountInput({ labels: ['경제'], suggestions: ['AI', '경제'] })
    expect(w.findAll('datalist option').map((o) => o.attributes('value'))).toEqual(['AI'])
    expect(input(w).attributes('list')).toBe('labels-suggestions')

    await type(w, 'ai')
    const warning = w.get('#labels-case')
    expect(warning.text()).toContain("이미 있는 라벨 'AI'와(과) 대소문자만 다릅니다.")
    expect(input(w).attributes('aria-describedby')).toContain('labels-case')

    await warning.get('button').trigger('click')
    expect(chips(w)).toEqual(['경제', 'AI'])
    expect(w.find('#labels-case').exists()).toBe(false)

    // 똑같은 이름이면 알리지 않는다
    await type(w, '경제')
    expect(w.find('#labels-case').exists()).toBe(false)
    w.unmount()
  })

  it('붙이지 않은 글자가 남아 있으면 폼 저장을 막는다 (setCustomValidity)', async () => {
    const w = mountInput()
    const el = input(w).element as HTMLInputElement
    expect(el.validity.valid).toBe(true)

    await type(w, 'AI')
    await nextTick()
    expect(el.validationMessage).toBe('입력한 라벨을 "추가"로 붙이거나 칸을 비워 주세요.')

    await pressEnter(w)
    await nextTick()
    expect(el.validity.valid).toBe(true)
    w.unmount()
  })

  it('서버 오류는 칸 아래에 보여 주고 입력 칸에 연결한다', () => {
    const w = mountInput({ serverError: '라벨은 30자까지 쓸 수 있습니다: …' })
    expect(w.get('#labels-error').text()).toBe('라벨은 30자까지 쓸 수 있습니다: …')
    expect(input(w).attributes('aria-describedby')).toContain('labels-error')
    expect(input(w).attributes('aria-invalid')).toBe('true')
    w.unmount()
  })

  it('라벨은 글자 그대로 보인다', () => {
    const w = mountInput({ labels: ['<b>굵게</b>'] })
    expect(w.find('.chip b').exists()).toBe(false)
    expect(chips(w)).toEqual(['<b>굵게</b>'])
    w.unmount()
  })
})
