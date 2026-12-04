import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import SourceFilter from '../SourceFilter.vue'
import { source } from '@/__tests__/support'

describe('SourceFilter', () => {
  const sources = [source(1, '한겨레'), source(2, '경향'), source(3, '닫은 블로그', false)]

  it('"전체"를 맨 앞에, 소스는 이름순으로 보여 주고 꺼진 소스는 구분한다', () => {
    const wrapper = mount(SourceFilter, { props: { sources, modelValue: null } })

    expect(wrapper.findAll('option').map((o) => o.text())).toEqual([
      '전체',
      '경향',
      '닫은 블로그 (꺼짐)',
      '한겨레',
    ])
  })

  it('소스를 고르면 그 id를, "전체"를 고르면 null을 알린다', async () => {
    const wrapper = mount(SourceFilter, { props: { sources, modelValue: null } })
    const select = wrapper.get('select')
    // 사용자가 목록에서 고르는 것처럼 몇 번째 옵션인지로 고른다.
    // (Vue는 :value="null"인 옵션에 value 속성을 붙이지 않아서, 값 문자열로는 "전체"를 고를 수 없다)
    const choose = async (text: string) => {
      select.element.selectedIndex = wrapper.findAll('option').findIndex((o) => o.text() === text)
      await select.trigger('change')
    }

    await choose('경향')
    await choose('전체')

    expect(wrapper.emitted('update:modelValue')).toEqual([[2], [null]])
  })

  it('고른 소스가 목록에 없으면 빈칸 대신 "소스 #id"로 보여 준다', () => {
    const wrapper = mount(SourceFilter, { props: { sources, modelValue: 99 } })

    const select = wrapper.get('select').element as HTMLSelectElement
    expect(select.selectedOptions[0]!.text).toBe('소스 #99')
  })

  it('소스 목록을 불러오지 못했으면 안내를 보여 준다', () => {
    const wrapper = mount(SourceFilter, {
      props: { sources: [], modelValue: null, unavailable: true },
    })

    expect(wrapper.findAll('option').map((o) => o.text())).toEqual(['전체'])
    expect(wrapper.text()).toContain('소스 목록을 불러오지 못했습니다.')
  })
})
