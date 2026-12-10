import { ApiError, describeError } from '@/api/client'
import type { OpmlFeed, OpmlImportResponse, SourceCreateRequest } from '@/api/types'
import { toDisplayUrl } from './displayUrl'

/** 후보 하나의 등록 상태. 보내지 않은 후보는 상태가 없다 */
export type RegisterState =
  | { status: 'registering' }
  | { status: 'registered'; sourceId: number }
  | { status: 'failed'; message: string }

/** 서버가 받는 OPML 파일의 최대 크기 (OpmlService.MAX_BYTES, 1MB). 넘으면 보내기 전에 막는다 */
export const MAX_OPML_BYTES = 1024 * 1024

/** 소스 이름 최대 길이 (Source.MAX_NAME_LENGTH, 코드 포인트) */
const MAX_NAME_LENGTH = 100

/** 파일을 읽지 못한 이유. 상태 코드로만 나눈다(서버 문구를 보고 분기하지 않음) */
export interface OpmlReadFailure {
  title: string
  /** 서버의 이유(detail). 없으면 null */
  detail: string | null
}

export const TOO_LARGE_TITLE = '파일이 너무 큽니다 (최대 1MB). 파일을 나눠서 가져오세요.'

/** 보내기 전에 크기를 본다. 서버도 413으로 막지만 1MB가 넘는 파일을 올려 보낼 이유가 없다 */
export function checkOpmlFile(file: Blob): OpmlReadFailure | null {
  return file.size > MAX_OPML_BYTES ? { title: TOO_LARGE_TITLE, detail: null } : null
}

/**
 * - 413: 1MB 초과 (화면에서 먼저 막지만 서버 한도가 바뀌거나 프록시가 막을 수 있다)
 * - 422: OPML이 아님, 피드 500개 초과 등. 서버 detail이 이유를 알려 준다
 * - 그 밖: describeError (서버에 닿지 못함 등)
 */
export function toOpmlReadFailure(error: unknown): OpmlReadFailure {
  if (error instanceof ApiError) {
    if (error.status === 413) return { title: TOO_LARGE_TITLE, detail: null }
    if (error.status === 422) {
      return { title: 'OPML 파일로 읽을 수 없습니다.', detail: error.message }
    }
  }
  return { title: describeError(error), detail: null }
}

/** 읽은 결과 한 줄 요약. 화면 낭독기가 읽는 안내 영역에 넣는다 */
export function importSummary(result: OpmlImportResponse): string {
  const { feeds, skipped } = result
  if (feeds.length === 0 && skipped.length === 0) return '이 파일에는 피드가 없습니다.'
  const registered = feeds.filter((f) => f.registeredSourceId !== null).length
  const parts = [`피드 ${feeds.length}개를 찾았습니다.`]
  if (registered > 0 && registered === feeds.length) parts.push('모두 이미 등록된 피드입니다.')
  else if (registered > 0) parts.push(`그중 ${registered}개는 이미 등록돼 있습니다.`)
  if (skipped.length > 0) parts.push(`등록할 수 없는 항목 ${skipped.length}개는 건너뜁니다.`)
  return parts.join(' ')
}

/**
 * 이름이 없는 후보(null)에 넣을 이름: 주소의 호스트(한글 도메인은 한글). 고칠 곳은 등록 뒤 수정 화면.
 * 소스 이름 최대 길이(100자)를 넘으면 자른다(아주 긴 호스트).
 */
export function fallbackName(url: string): string {
  const display = toDisplayUrl(url)
  const authority = /^[^:/?#]+:\/\/([^/?#]*)/u.exec(display)?.[1] ?? ''
  const host = authority.slice(authority.lastIndexOf('@') + 1).replace(/:\d*$/u, '')
  const name = host === '' ? display : host
  return [...name].slice(0, MAX_NAME_LENGTH).join('')
}

/** 화면과 등록 요청에 쓰는 후보 이름 */
export function candidateName(feed: OpmlFeed): string {
  return feed.name ?? fallbackName(feed.url)
}

/**
 * 고를 수 있는 후보인지: 이미 등록된 후보(서버가 알려 줌)와 이번에 등록한 후보는 다시 보내면 409라 고르지 않는다.
 * 실패한 후보는 다시 고를 수 있다
 */
export function isSelectable(feed: OpmlFeed, state: RegisterState | undefined): boolean {
  return feed.registeredSourceId === null && state?.status !== 'registered'
}

/** 후보 하나의 등록 요청. 주기는 보내지 않는다(서버 기본 30분) */
export function toCreateRequest(feed: OpmlFeed): SourceCreateRequest {
  return { name: candidateName(feed), type: 'RSS', url: feed.url, labels: feed.labels }
}

/**
 * 등록 하나가 실패한 이유 (그 후보 줄에 보여 준다).
 * 409는 그사이 같은 주소가 등록된 것이라 "이미 등록됨"으로(서버 문구는 주소가 겹쳐 길다).
 */
export function registerFailureMessage(error: unknown): string {
  if (error instanceof ApiError && error.status === 409) return '이미 등록된 주소입니다.'
  return describeError(error)
}

/** 등록을 끝낸 뒤 요약 */
export function registerSummary(counts: {
  registered: number
  failed: number
  /** 모두 보내기 전에 멈췄으면 남은 수 */
  remaining: number
}): string {
  const parts = [`${counts.registered}개 등록했습니다.`]
  if (counts.failed > 0) parts.push(`${counts.failed}개는 등록하지 못했습니다.`)
  if (counts.remaining > 0) parts.push(`${counts.remaining}개는 보내지 않고 멈췄습니다.`)
  return parts.join(' ')
}

/**
 * 내보낸 뒤 안내. 서버는 RSS 소스만 넣으므로(꺼진 소스 포함) HTML 소스가 있으면 빠졌다고 알린다.
 * HTML 소스 수는 화면이 이미 받은 소스 목록으로 센다(받은 파일을 열어 보지 않음)
 */
export function exportMessage(filename: string, htmlSourceCount: number): string {
  const base = `'${filename}' 파일을 내려받았습니다. RSS 소스만 들어 있습니다(꺼진 소스 포함).`
  return htmlSourceCount > 0
    ? `${base} HTML 소스 ${htmlSourceCount}개는 OPML로 나타낼 수 없어 빠졌습니다.`
    : base
}
