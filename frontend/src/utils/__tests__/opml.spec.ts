import { describe, expect, it } from 'vitest'
import { ApiError, NetworkError } from '@/api/client'
import type { OpmlFeed } from '@/api/types'
import {
  candidateName,
  checkOpmlFile,
  exportMessage,
  fallbackName,
  importSummary,
  isSelectable,
  MAX_OPML_BYTES,
  registerFailureMessage,
  registerSummary,
  toCreateRequest,
  toOpmlReadFailure,
} from '../opml'

function feed(overrides: Partial<OpmlFeed> = {}): OpmlFeed {
  return {
    url: 'https://a.example/rss',
    name: '에이',
    labels: [],
    registeredSourceId: null,
    ...overrides,
  }
}

function problem(status: number, detail: string, extra: object = {}) {
  return new ApiError(status, { status, title: 'Error', detail, ...extra })
}

describe('checkOpmlFile', () => {
  it('1MB까지는 보내고, 넘으면 보내기 전에 막는다', () => {
    expect(checkOpmlFile(new Blob([new Uint8Array(MAX_OPML_BYTES)]))).toBeNull()
    expect(checkOpmlFile(new Blob([new Uint8Array(MAX_OPML_BYTES + 1)]))).toEqual({
      title: '파일이 너무 큽니다 (최대 1MB). 파일을 나눠서 가져오세요.',
      detail: null,
    })
  })
})

describe('toOpmlReadFailure', () => {
  it('413은 크기 안내, 422는 읽을 수 없다는 안내와 서버 이유', () => {
    expect(toOpmlReadFailure(problem(413, 'OPML 파일이 너무 큽니다 (최대 1MB)'))).toEqual({
      title: '파일이 너무 큽니다 (최대 1MB). 파일을 나눠서 가져오세요.',
      detail: null,
    })
    expect(
      toOpmlReadFailure(problem(422, 'OPML 파일이 아닙니다 (최상위 요소가 <opml>이 아님)')),
    ).toEqual({
      title: 'OPML 파일로 읽을 수 없습니다.',
      detail: 'OPML 파일이 아닙니다 (최상위 요소가 <opml>이 아님)',
    })
  })

  it('그 밖은 다른 요청과 같은 문구', () => {
    expect(toOpmlReadFailure(new NetworkError(new TypeError('x')))).toEqual({
      title: '서버에 연결할 수 없습니다.',
      detail: null,
    })
    expect(toOpmlReadFailure(new ApiError(502, null)).title).toContain('서버에 연결할 수 없습니다')
  })
})

describe('importSummary', () => {
  it('찾은 수, 이미 등록된 수, 건너뛴 수를 알린다', () => {
    expect(importSummary({ feeds: [feed(), feed()], skipped: [] })).toBe('피드 2개를 찾았습니다.')
    expect(
      importSummary({
        feeds: [feed(), feed({ registeredSourceId: 3 })],
        skipped: [{ title: null, xmlUrl: 'ftp://x', reason: 'http/https 주소가 아님' }],
      }),
    ).toBe(
      '피드 2개를 찾았습니다. 그중 1개는 이미 등록돼 있습니다. 등록할 수 없는 항목 1개는 건너뜁니다.',
    )
  })

  it('모두 등록됐거나, 피드가 없으면 따로 알린다', () => {
    expect(importSummary({ feeds: [feed({ registeredSourceId: 3 })], skipped: [] })).toBe(
      '피드 1개를 찾았습니다. 모두 이미 등록된 피드입니다.',
    )
    expect(importSummary({ feeds: [], skipped: [] })).toBe('이 파일에는 피드가 없습니다.')
    expect(
      importSummary({ feeds: [], skipped: [{ title: null, xmlUrl: '', reason: '비어 있음' }] }),
    ).toBe('피드 0개를 찾았습니다. 등록할 수 없는 항목 1개는 건너뜁니다.')
  })
})

describe('fallbackName, candidateName', () => {
  it('이름이 없으면 주소의 호스트(한글 도메인은 한글, 사용자 정보·포트 빼고)', () => {
    expect(fallbackName('https://blog.example.com/feed.xml')).toBe('blog.example.com')
    expect(fallbackName('https://xn--bj0bj06e.kr/rss')).toBe('한글.kr')
    expect(fallbackName('http://user@feeds.example.com:8080/rss')).toBe('feeds.example.com')
    expect(candidateName(feed({ name: null, url: 'https://b.example/rss' }))).toBe('b.example')
    expect(candidateName(feed({ name: '이름' }))).toBe('이름')
  })

  it('소스 이름 한도(100자)를 넘는 호스트는 자른다', () => {
    const host = `${'a'.repeat(60)}.${'b'.repeat(60)}.example`
    expect(fallbackName(`https://${host}/rss`)).toBe(host.slice(0, 100))
  })
})

describe('toCreateRequest', () => {
  it('RSS로, 라벨과 함께, 주기는 보내지 않는다', () => {
    expect(toCreateRequest(feed({ name: null, labels: ['AI', '뉴스'] }))).toEqual({
      name: 'a.example',
      type: 'RSS',
      url: 'https://a.example/rss',
      labels: ['AI', '뉴스'],
    })
  })
})

describe('isSelectable', () => {
  it('이미 등록된 후보와 이번에 등록한 후보는 고르지 않는다 (실패는 다시 고를 수 있음)', () => {
    expect(isSelectable(feed(), undefined)).toBe(true)
    expect(isSelectable(feed({ registeredSourceId: 3 }), undefined)).toBe(false)
    expect(isSelectable(feed(), { status: 'registered', sourceId: 9 })).toBe(false)
    expect(isSelectable(feed(), { status: 'failed', message: 'x' })).toBe(true)
  })
})

describe('registerFailureMessage', () => {
  it('409는 짧게, 그 밖은 다른 요청과 같은 문구(검증 실패는 필드까지)', () => {
    expect(registerFailureMessage(problem(409, '이미 등록된 URL: https://a.example/rss'))).toBe(
      '이미 등록된 주소입니다.',
    )
    expect(
      registerFailureMessage(
        problem(400, '입력값이 올바르지 않습니다', {
          errors: [{ field: 'labels', message: '라벨은 30자 이하여야 합니다' }],
        }),
      ),
    ).toBe('입력값이 올바르지 않습니다 (labels: 라벨은 30자 이하여야 합니다)')
  })
})

describe('registerSummary', () => {
  it('등록·실패·멈춘 수를 있는 것만', () => {
    expect(registerSummary({ registered: 3, failed: 0, remaining: 0 })).toBe('3개 등록했습니다.')
    expect(registerSummary({ registered: 1, failed: 2, remaining: 4 })).toBe(
      '1개 등록했습니다. 2개는 등록하지 못했습니다. 4개는 보내지 않고 멈췄습니다.',
    )
  })
})

describe('exportMessage', () => {
  it('파일 이름과 들어간 것을 알리고, HTML 소스가 있으면 빠졌다고 알린다', () => {
    expect(exportMessage('a.opml', 0)).toBe(
      "'a.opml' 파일을 내려받았습니다. RSS 소스만 들어 있습니다(꺼진 소스 포함).",
    )
    expect(exportMessage('a.opml', 2)).toBe(
      "'a.opml' 파일을 내려받았습니다. RSS 소스만 들어 있습니다(꺼진 소스 포함). HTML 소스 2개는 OPML로 나타낼 수 없어 빠졌습니다.",
    )
  })
})
