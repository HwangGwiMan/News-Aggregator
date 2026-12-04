import { describe, expect, it } from 'vitest'
import { ApiError, NetworkError } from '@/api/client'
import {
  buildCreateRequest,
  buildSourcePatch,
  initialFormValues,
  toFormErrors,
} from '../sourceForm'
import { source } from '@/__tests__/support'

describe('initialFormValues', () => {
  it('등록이면 기본값(RSS, 30분)', () => {
    expect(initialFormValues()).toEqual({
      name: '',
      type: 'RSS',
      url: '',
      fetchIntervalMinutes: 30,
    })
  })

  it('수정이면 그 소스의 값', () => {
    expect(initialFormValues(source(1, '경향', true, { fetchIntervalMinutes: 60 }))).toEqual({
      name: '경향',
      type: 'RSS',
      url: 'https://source1.example.com/rss',
      fetchIntervalMinutes: 60,
    })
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
      }),
    ).toEqual({ name: '경향', type: 'RSS', url: 'https://a.example/rss', fetchIntervalMinutes: 15 })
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

  it('유형과 켜짐 상태는 보내지 않는다', () => {
    expect(buildSourcePatch(original, { ...values, type: 'HTML' })).toEqual({})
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
