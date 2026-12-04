import { describe, expect, it } from 'vitest'
import {
  emptyHtmlFormValues,
  sameHtmlSelectors,
  timeZoneSuggestions,
  toHtmlFormValues,
  toHtmlSelectors,
} from '../htmlSelectors'
import type { HtmlSelectors } from '@/api/types'

const selectors = (overrides: Partial<HtmlSelectors> = {}): HtmlSelectors => ({
  itemSelector: 'ul.news > li',
  linkSelector: null,
  titleSelector: null,
  summarySelector: null,
  publishedAtSelector: null,
  timeZone: null,
  ...overrides,
})

describe('toHtmlFormValues', () => {
  it('서버의 null(기본값)은 빈 칸으로, 없으면 모두 빈 칸', () => {
    expect(toHtmlFormValues(selectors({ timeZone: 'Asia/Seoul' }))).toEqual({
      ...emptyHtmlFormValues(),
      itemSelector: 'ul.news > li',
      timeZone: 'Asia/Seoul',
    })
    expect(toHtmlFormValues(null)).toEqual(emptyHtmlFormValues())
  })
})

describe('toHtmlSelectors', () => {
  it('앞뒤 공백을 지우고 빈 칸(공백뿐 포함)은 null로 보낸다', () => {
    expect(
      toHtmlSelectors({
        ...emptyHtmlFormValues(),
        itemSelector: '  article ',
        linkSelector: ' h2 a ',
        summarySelector: '   ',
      }),
    ).toEqual(selectors({ itemSelector: 'article', linkSelector: 'h2 a' }))
  })
})

describe('sameHtmlSelectors', () => {
  it('칸마다 비교하고, null끼리만 같다', () => {
    expect(sameHtmlSelectors(selectors(), selectors())).toBe(true)
    expect(sameHtmlSelectors(selectors(), selectors({ timeZone: 'UTC' }))).toBe(false)
    expect(sameHtmlSelectors(null, null)).toBe(true)
    expect(sameHtmlSelectors(null, selectors())).toBe(false)
  })
})

describe('timeZoneSuggestions', () => {
  it('자주 쓰는 시간대를 앞에 두고 겹치지 않게 한다', () => {
    const zones = timeZoneSuggestions()

    expect(zones.slice(0, 2)).toEqual(['Asia/Seoul', 'UTC'])
    expect(new Set(zones).size).toBe(zones.length)
  })
})
