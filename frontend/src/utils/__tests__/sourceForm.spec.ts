import { describe, expect, it } from 'vitest'
import { ApiError, NetworkError } from '@/api/client'
import {
  buildCreateRequest,
  buildSourcePatch,
  fieldId,
  initialFormValues,
  toFormErrors,
} from '../sourceForm'
import { emptyHtmlFormValues } from '../htmlSelectors'
import type { HtmlSelectors } from '@/api/types'
import { source } from '@/__tests__/support'

describe('initialFormValues', () => {
  it('등록이면 기본값(RSS, 30분)', () => {
    expect(initialFormValues()).toEqual({
      name: '',
      type: 'RSS',
      url: '',
      fetchIntervalMinutes: 30,
      labels: [],
      html: emptyHtmlFormValues(),
    })
  })

  it('수정이면 그 소스의 값', () => {
    expect(
      initialFormValues(
        source(1, '경향', true, { fetchIntervalMinutes: 60, labels: ['AI', '경제'] }),
      ),
    ).toEqual({
      name: '경향',
      type: 'RSS',
      url: 'https://source1.example.com/rss',
      fetchIntervalMinutes: 60,
      labels: ['AI', '경제'],
      html: emptyHtmlFormValues(),
    })
  })
})

describe('한글 도메인 주소 (수정 폼은 한글로 보여 준다)', () => {
  const korean = source(1, '한글', true, { url: 'https://xn--bj0bj06e.kr/rss' })

  it('처음 값의 주소는 한글로', () => {
    expect(initialFormValues(korean).url).toBe('https://한글.kr/rss')
  })

  it('주소에 손대지 않으면 PATCH에 넣지 않는다 (원래 주소도 한글로 바꿔 비교)', () => {
    expect(buildSourcePatch(korean, { ...initialFormValues(korean), name: '한글 뉴스' })).toEqual({
      name: '한글 뉴스',
    })
  })

  it('주소를 바꾸면 고친 그대로 보낸다 (서버가 punycode로 바꿈)', () => {
    expect(
      buildSourcePatch(korean, { ...initialFormValues(korean), url: 'https://한글.kr/feed' }),
    ).toEqual({ url: 'https://한글.kr/feed' })
  })
})

describe('buildCreateRequest', () => {
  it('이름과 URL의 앞뒤 공백을 지운다', () => {
    expect(
      buildCreateRequest({
        name: '  경향 ',
        type: 'RSS',
        url: ' https://a.example/rss\n',
        fetchIntervalMinutes: 15,
        labels: [],
        html: emptyHtmlFormValues(),
      }),
    ).toEqual({ name: '경향', type: 'RSS', url: 'https://a.example/rss', fetchIntervalMinutes: 15 })
  })

  it('라벨이 있으면 정리하고 같은 이름을 하나로 줄여 담는다 (없으면 보내지 않음)', () => {
    expect(
      buildCreateRequest({
        ...initialFormValues(),
        name: '경향',
        url: 'https://a.example/rss',
        labels: [' AI ', '경제\u3000뉴스', 'AI'],
      }).labels,
    ).toEqual(['AI', '경제 뉴스'])
  })

  it('HTML이면 선택자 설정을 담고(빈 칸은 null), RSS면 입력해 둔 선택자가 있어도 담지 않는다', () => {
    const html = { ...emptyHtmlFormValues(), itemSelector: ' li.item ', timeZone: 'Asia/Seoul' }
    const base = {
      name: '사이트',
      url: 'https://a.example/news',
      fetchIntervalMinutes: 30,
      labels: [],
      html,
    }

    expect(buildCreateRequest({ ...base, type: 'HTML' }).html).toEqual({
      itemSelector: 'li.item',
      linkSelector: null,
      titleSelector: null,
      summarySelector: null,
      publishedAtSelector: null,
      timeZone: 'Asia/Seoul',
    })
    expect(buildCreateRequest({ ...base, type: 'RSS' })).not.toHaveProperty('html')
  })
})

describe('buildSourcePatch', () => {
  const original = source(1, '경향', true, { url: 'https://a.example/rss' })
  const values = initialFormValues(original)

  it('바뀐 것이 없으면 빈 객체', () => {
    expect(buildSourcePatch(original, values)).toEqual({})
  })

  it('공백만 다르면 바뀐 것으로 보지 않는다', () => {
    expect(
      buildSourcePatch(original, { ...values, name: ' 경향 ', url: 'https://a.example/rss ' }),
    ).toEqual({})
  })

  it('바뀐 필드만 담는다', () => {
    expect(buildSourcePatch(original, { ...values, name: '경향신문' })).toEqual({
      name: '경향신문',
    })
    expect(buildSourcePatch(original, { ...values, fetchIntervalMinutes: 60 })).toEqual({
      fetchIntervalMinutes: 60,
    })
    expect(
      buildSourcePatch(original, { ...values, url: ' https://b.example/rss', name: '경향' }),
    ).toEqual({ url: 'https://b.example/rss' })
  })

  describe('라벨', () => {
    const labeled = source(3, '경향', true, { labels: ['AI', '경제'] })
    const labeledValues = initialFormValues(labeled)

    it('순서만 다르거나 공백만 다르면 보내지 않는다 (서버는 이름순으로 준다)', () => {
      expect(buildSourcePatch(labeled, { ...labeledValues, labels: ['경제', ' AI'] })).toEqual({})
    })

    it('바뀌면 목록 전체를, 모두 빼면 []를 보낸다', () => {
      expect(
        buildSourcePatch(labeled, { ...labeledValues, labels: ['AI', '경제', '국제'] }),
      ).toEqual({ labels: ['AI', '경제', '국제'] })
      expect(buildSourcePatch(labeled, { ...labeledValues, labels: ['AI'] })).toEqual({
        labels: ['AI'],
      })
      expect(buildSourcePatch(labeled, { ...labeledValues, labels: [] })).toEqual({ labels: [] })
    })

    it('대소문자는 다른 라벨이다', () => {
      expect(buildSourcePatch(labeled, { ...labeledValues, labels: ['ai', '경제'] })).toEqual({
        labels: ['ai', '경제'],
      })
    })
  })

  it('유형과 켜짐 상태는 보내지 않는다', () => {
    expect(buildSourcePatch(original, { ...values, type: 'HTML' })).toEqual({})
  })

  describe('HTML 소스', () => {
    const html: HtmlSelectors = {
      itemSelector: 'li.item',
      linkSelector: 'a.title',
      titleSelector: null,
      summarySelector: null,
      publishedAtSelector: null,
      timeZone: null,
    }
    const htmlSource = source(2, '사이트', true, { type: 'HTML', html })
    const htmlValues = initialFormValues(htmlSource)

    it('선택자가 그대로거나 공백만 다르면 html을 보내지 않는다', () => {
      expect(buildSourcePatch(htmlSource, htmlValues)).toEqual({})
      expect(
        buildSourcePatch(htmlSource, {
          ...htmlValues,
          html: { ...htmlValues.html, itemSelector: ' li.item ', summarySelector: '  ' },
        }),
      ).toEqual({})
    })

    it('하나라도 바뀌면 설정 전체(6칸)를 보낸다', () => {
      expect(
        buildSourcePatch(htmlSource, {
          ...htmlValues,
          html: { ...htmlValues.html, timeZone: 'Asia/Seoul' },
        }),
      ).toEqual({ html: { ...html, timeZone: 'Asia/Seoul' } })
    })

    it('선택자를 비우면 null로 보내 기본값으로 돌아간다', () => {
      expect(
        buildSourcePatch(htmlSource, {
          ...htmlValues,
          html: { ...htmlValues.html, linkSelector: '' },
        }).html,
      ).toEqual({ ...html, linkSelector: null })
    })
  })
})

describe('toFormErrors', () => {
  const problem = (status: number, extra: object = {}) =>
    new ApiError(status, { status, detail: '입력값이 올바르지 않습니다', ...extra })

  it('검증 실패는 칸별로 나누고, 한 칸에 여럿이면 이어 붙인다', () => {
    const result = toFormErrors(
      problem(400, {
        errors: [
          { field: 'name', message: '비어 있을 수 없습니다' },
          { field: 'name', message: '100자 이하여야 합니다' },
          { field: 'url', message: 'http 또는 https로 시작하는 절대 URL이어야 합니다' },
        ],
      }),
    )

    expect(result.fields).toEqual({
      name: '비어 있을 수 없습니다, 100자 이하여야 합니다',
      url: 'http 또는 https로 시작하는 절대 URL이어야 합니다',
    })
    expect(result.message).toBe('입력값을 확인해 주세요.')
  })

  it('선택자 오류(html.itemSelector 등)는 그 칸에 붙인다', () => {
    const result = toFormErrors(
      problem(400, {
        errors: [
          { field: 'html.itemSelector', message: '올바른 CSS 선택자가 아닙니다' },
          { field: 'html.timeZone', message: '알 수 없는 시간대입니다 (예: Asia/Seoul, UTC)' },
        ],
      }),
    )

    expect(result.fields).toEqual({
      'html.itemSelector': '올바른 CSS 선택자가 아닙니다',
      'html.timeZone': '알 수 없는 시간대입니다 (예: Asia/Seoul, UTC)',
    })
    expect(fieldId('html.itemSelector')).toBe('source-html-itemSelector')
  })

  it('폼에 없는 필드(html 등)의 오류는 위쪽 문구에 덧붙인다', () => {
    const result = toFormErrors(
      problem(400, {
        errors: [{ field: 'html', message: 'HTML 소스에는 html 설정이 필요합니다' }],
      }),
    )

    expect(result.fields).toEqual({})
    expect(result.message).toBe(
      '입력값이 올바르지 않습니다 (html: HTML 소스에는 html 설정이 필요합니다)',
    )
  })

  it('409(URL 중복)는 URL 칸에 서버 문구를 보여 준다', () => {
    const result = toFormErrors(
      new ApiError(409, { status: 409, detail: '이미 등록된 URL: https://a.example/rss' }),
    )

    expect(result.fields).toEqual({ url: '이미 등록된 URL: https://a.example/rss' })
  })

  it('그 밖의 오류는 위쪽 문구만', () => {
    expect(toFormErrors(new NetworkError(new TypeError('x')))).toEqual({
      fields: {},
      message: '서버에 연결할 수 없습니다.',
    })
    expect(toFormErrors(problem(400)).fields).toEqual({})
  })
})
