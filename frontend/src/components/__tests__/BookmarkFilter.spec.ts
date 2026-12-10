import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import BookmarkFilter from '../BookmarkFilter.vue'

describe('BookmarkFilter', () => {
  it('토글 버튼으로 켜고 끈다 (v-model)', async () => {
    const wrapper = mount(BookmarkFilter, { props: { modelValue: false } })
    const button = wrapper.get('button')
    expect(button.attributes('type')).toBe('button')
    expect(button.attributes('aria-pressed')).toBe('false')
    expect(button.text()).toBe('☆ 즐겨찾기만')

    await button.trigger('click')
    expect(wrapper.emitted('update:modelValue')).toEqual([[true]])

    await wrapper.setProps({ modelValue: true })
    expect(button.attributes('aria-pressed')).toBe('true')
    expect(button.text()).toBe('★ 즐겨찾기만')
    await button.trigger('click')
    expect(wrapper.emitted('update:modelValue')).toEqual([[true], [false]])
  })

  it('별은 이름이 아니므로 화면 낭독기에서 숨긴다', () => {
    const wrapper = mount(BookmarkFilter, { props: { modelValue: false } })
    expect(wrapper.get('[aria-hidden="true"]').text()).toBe('☆')
  })
})
