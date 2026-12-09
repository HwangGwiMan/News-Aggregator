import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import LabelFilter from '../LabelFilter.vue'

type Props = InstanceType<typeof LabelFilter>['$props']

function mountFilter(props: Partial<Props>) {
  return mount(LabelFilter, { props: { labels: ['AI', '경제'], modelValue: null, ...props } })
}

const chips = (wrapper: ReturnType<typeof mountFilter>) =>
  wrapper.findAll('button').map((b) => ({ text: b.text(), pressed: b.attributes('aria-pressed') }))

describe('LabelFilter', () => {
  it('"전체"와 라벨을 토글 버튼으로 보여 주고, 고른 것만 눌린 상태다', () => {
    const wrapper = mountFilter({ modelValue: '경제' })

    expect(wrapper.get('[role="group"]').attributes('aria-labelledby')).toBe('label-filter-title')
    expect(wrapper.get('#label-filter-title').text()).toBe('라벨')
    expect(chips(wrapper)).toEqual([
      { text: '전체', pressed: 'false' },
      { text: 'AI', pressed: 'false' },
      { text: '경제', pressed: 'true' },
    ])
    expect(chips(mountFilter({ modelValue: null }))[0]!.pressed).toBe('true')
  })

  it('라벨을 누르면 그 라벨을, 고른 라벨을 다시 누르거나 "전체"를 누르면 null을 알린다', async () => {
    const wrapper = mountFilter({ modelValue: null })
    const button = (text: string) => wrapper.findAll('button').find((b) => b.text() === text)!

    await button('AI').trigger('click')
    expect(wrapper.emitted('update:modelValue')).toEqual([['AI']])

    await wrapper.setProps({ modelValue: 'AI' })
    await button('AI').trigger('click')
    await wrapper.setProps({ modelValue: '경제' })
    await button('전체').trigger('click')
    expect(wrapper.emitted('update:modelValue')).toEqual([['AI'], [null], [null]])
  })

  it('고른 라벨이 목록에 없으면(지운 라벨, 목록을 못 받음) 맨 앞에 따로 보여 준다', () => {
    const wrapper = mountFilter({ modelValue: '옛 라벨' })

    expect(chips(wrapper).map((c) => c.text)).toEqual(['전체', '옛 라벨', 'AI', '경제'])
    expect(chips(wrapper)[1]!.pressed).toBe('true')
  })

  it('라벨이 없고 고른 것도 없으면 아무것도 그리지 않는다', () => {
    expect(mountFilter({ labels: [] }).find('.label-filter').exists()).toBe(false)
    expect(mountFilter({ labels: [], modelValue: 'AI' }).find('.label-filter').exists()).toBe(true)
  })

  it('목록을 불러오지 못하면 알리고 "전체"는 그대로 고를 수 있다', () => {
    const wrapper = mountFilter({ labels: [], unavailable: true })

    expect(wrapper.get('[role="status"]').text()).toBe('라벨 목록을 불러오지 못했습니다.')
    expect(chips(wrapper)).toEqual([{ text: '전체', pressed: 'true' }])
  })

  it('주소의 라벨을 쓸 수 없으면(invalid) 어느 버튼도 눌린 상태로 보이지 않는다', () => {
    const wrapper = mountFilter({ modelValue: null, invalid: true })

    expect(chips(wrapper).every((c) => c.pressed === 'false')).toBe(true)
  })

  it('라벨 이름에 섞인 HTML은 글자 그대로 보인다', () => {
    const wrapper = mountFilter({ labels: ['<b>AI</b>'] })

    expect(wrapper.findAll('button')[1]!.text()).toBe('<b>AI</b>')
    expect(wrapper.find('b').exists()).toBe(false)
  })
})
