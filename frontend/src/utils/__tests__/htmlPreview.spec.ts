import { describe, expect, it } from 'vitest'
import { ApiError, NetworkError } from '@/api/client'
import type { HtmlPreviewResponse } from '@/api/types'
import { emptyHtmlFormValues } from '../htmlSelectors'
import {
  previewSummary,
  samePreviewRequest,
  toPreviewFailure,
  toPreviewRequest,
} from '../htmlPreview'

function problem(status: number, detail: string, extra: object = {}) {
  return new ApiError(status, { status, title: 'Error', detail, ...extra })
}

describe('toPreviewRequest', () => {
  it('주소 앞뒤 공백을 지우고 선택자는 등록과 같이 정리한다 (빈 칸 = null)', () => {
    const html = { ...emptyHtmlFormValues(), itemSelector: ' li ', titleSelector: '  ' }
    expect(toPreviewRequest(' https://a.example/news ', html)).toEqual({
      url: 'https://a.example/news',
      html: {
        itemSelector: 'li',
        linkSelector: null,
        titleSelector: null,
        summarySelector: null,
        publishedAtSelector: null,
        timeZone: null,
      },
    })
  })
})

describe('samePreviewRequest', () => {
  const base = toPreviewRequest('https://a.example', {
    ...emptyHtmlFormValues(),
    itemSelector: 'li',
  })

  it('공백만 다르면 같은 입력으로 본다', () => {
    const other = toPreviewRequest(' https://a.example ', {
      ...emptyHtmlFormValues(),
      itemSelector: ' li ',
      linkSelector: ' ',
    })
    expect(samePreviewRequest(base, other)).toBe(true)
  })

  it('주소나 선택자 하나라도 다르면 다른 입력이다', () => {
    expect(samePreviewRequest(base, { ...base, url: 'https://b.example' })).toBe(false)
    expect(
      samePreviewRequest(base, { ...base, html: { ...base.html, summarySelector: 'p' } }),
    ).toBe(false)
  })
})

describe('toPreviewFailure', () => {
  it('400 + errors는 칸별 오류로 나눈다', () => {
    const failure = toPreviewFailure(
      problem(400, '입력값이 올바르지 않습니다', {
        errors: [{ field: 'html.itemSelector', message: '올바른 CSS 선택자가 아닙니다' }],
      }),
    )
    expect(failure).toEqual({
      kind: 'fields',
      fields: { 'html.itemSelector': '올바른 CSS 선택자가 아닙니다' },
      title: '입력값을 확인해 주세요.',
      detail: null,
    })
  })

  it('422는 입력을 고쳐야 하는 실패, 서버 문구는 그대로 덧붙인다', () => {
    expect(toPreviewFailure(problem(422, '기사 선택자에 맞는 요소가 없음 (li)'))).toEqual({
      kind: 'input',
      title: '주소나 선택자를 확인해 주세요.',
      detail: '기사 선택자에 맞는 요소가 없음 (li)',
    })
  })

  it('본문이 있는 502는 상대 사이트 문제', () => {
    const failure = toPreviewFailure(problem(502, '가져오기 실패 [https://a.example]: HTTP 404'))
    expect(failure.kind).toBe('remote')
    expect(failure.title).toContain('상대 사이트에서 페이지를 받지 못했습니다')
    expect(failure.detail).toBe('가져오기 실패 [https://a.example]: HTTP 404')
  })

  it('본문 없는 502(앞단 프록시)와 네트워크 오류는 "서버에 연결할 수 없음"', () => {
    const proxy = toPreviewFailure(new ApiError(502, null))
    expect(proxy.kind).toBe('other')
    expect(proxy.title).toContain('서버에 연결할 수 없습니다')
    expect(toPreviewFailure(new NetworkError(new TypeError('x')))).toEqual({
      kind: 'other',
      title: '서버에 연결할 수 없습니다.',
      detail: null,
    })
  })

  it('예상하지 못한 오류는 내부 메시지를 보여 주지 않는다', () => {
    expect(toPreviewFailure(new Error('secret')).title).toBe('알 수 없는 오류가 발생했습니다.')
  })
})

describe('previewSummary', () => {
  const result: HtmlPreviewResponse = {
    finalUrl: null,
    matchedCount: 4,
    maxItems: 200,
    articleCount: 3,
    articles: [],
    skippedCount: 1,
    skipped: [],
  }

  it('맞은 요소, 저장될 기사, 건너뛸 기사 수를 한 줄로', () => {
    expect(previewSummary(result)).toBe(
      '미리보기 결과: 맞은 요소 4개, 저장될 기사 3개, 건너뛸 기사 1개',
    )
  })

  it('건너뛸 기사가 없으면 빼고 말한다', () => {
    expect(previewSummary({ ...result, articleCount: 4, skippedCount: 0 })).toBe(
      '미리보기 결과: 맞은 요소 4개, 저장될 기사 4개',
    )
  })
})
