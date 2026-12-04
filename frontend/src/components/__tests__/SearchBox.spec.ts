import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import SearchBox from '../SearchBox.vue'

let wrapper: VueWrapper | undefined
afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
})

function mountBox(query = '') {
  wrapper = mount(SearchBox, { props: { query }, attachTo: document.body })
  return wrapper
}

const input = (w: VueWrapper) => w.get('#item-search').element as HTMLInputElement

describe('SearchBox', () => {
  it('검색 폼(role=search)이고 이름표가 붙은 검색 칸이다', () => {
    const w = mountBox('경제')

    expect(w.get('form').attributes('role')).toBe('search')
    expect(w.get('label').attributes('for')).toBe('item-search')
    expect(input(w).type).toBe('search')
    expect(input(w).value).toBe('경제')
  })

  it('칠 때는 보내지 않고, 보낼 때 정리한 검색어를 알린다', async () => {
    const w = mountBox()

    await w.get('#item-search').setValue('  경제　금리 경제 ')
    expect(w.emitted('search')).toBeUndefined()
    await w.get('form').trigger('submit')

    expect(w.emitted('search')).toEqual([['경제 금리']])
  })

  it('비우고 보내면 null(검색 지우기)', async () => {
    const w = mountBox('경제')

    await w.get('#item-search').setValue('   ')
    await w.get('form').trigger('submit')

    expect(w.emitted('search')).toEqual([[null]])
  })

  it('한도를 넘으면 칸 아래에 알리고 보내지 않는다', async () => {
    const w = mountBox()

    await w.get('#item-search').setValue('a b c d e f')

    const message = '검색어는 5단어까지 넣을 수 있습니다. (지금 6단어)'
    expect(w.get('#item-search-message').text()).toBe(message)
    expect(w.get('#item-search').attributes('aria-invalid')).toBe('true')
    expect(input(w).validationMessage).toBe(message)
    await w.get('form').trigger('submit')
    expect(w.emitted('search')).toBeUndefined()

    await w.get('#item-search').setValue('a b c d e')
    expect(w.get('#item-search-message').text()).toBe('')
    expect(w.get('#item-search').attributes('aria-invalid')).toBeUndefined()
    expect(input(w).validationMessage).toBe('')
  })

  it('주소의 검색어가 바뀌면(뒤로 가기 등) 입력 칸도 따라간다', async () => {
    const w = mountBox('경제')

    await w.setProps({ query: '금리' })

    expect(input(w).value).toBe('금리')
  })
})
