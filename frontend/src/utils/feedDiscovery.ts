import type { DiscoveredFeed, FeedDiscoveryResponse, FeedType } from '@/api/types'
import { toDisplayUrl } from './displayUrl'
import { toRemoteFailure, type RemoteFailure } from './remoteFailure'

/** 피드 찾기 실패. 나누는 기준은 미리보기와 같다 (`toRemoteFailure`) */
export type DiscoveryFailure = RemoteFailure

/**
 * 422에는 "바로 등록할 수 있다"를 덧붙인다: robots.txt가 막은 경로의 피드 주소를 넣으면 찾기는 422지만,
 * RSS 소스는 robots.txt를 보지 않아 등록은 된다 (백엔드 #97 메모)
 */
export function toDiscoveryFailure(error: unknown): DiscoveryFailure {
  return toRemoteFailure(error, {
    input: '주소를 확인해 주세요. 피드 주소를 알고 있으면 찾지 않고 바로 등록할 수 있습니다.',
    remote: '사이트에서 페이지를 받지 못했습니다. 잠시 후 다시 시도해 주세요.',
  })
}

/** 결과 한 줄 요약. 화면 낭독기가 읽는 안내 영역에 넣는다 */
export function discoverySummary(result: FeedDiscoveryResponse): string {
  return result.feeds.length === 0
    ? '이 페이지는 피드를 알려 주지 않습니다. 사이트에서 RSS 링크를 찾아 주소 칸에 직접 넣어 주세요.'
    : `피드 ${result.feeds.length}개를 찾았습니다.`
}

/** 후보를 부를 이름: 제목, 없으면 주소(한글 도메인은 한글) */
export function feedLabel(feed: DiscoveredFeed): string {
  return feed.title ?? toDisplayUrl(feed.url)
}

export function feedTypeLabel(type: FeedType): string {
  return type === 'ATOM' ? 'Atom' : 'RSS'
}

/** 폼에서 피드 고르기에 쓰는 칸 값. autoName은 앞서 고른 후보로 자동으로 채운 이름(없으면 null) */
export interface FeedPickState {
  url: string
  name: string
  autoName: string | null
}

/**
 * 후보를 고르면 칸을 어떻게 채우는지. 저장은 사용자가 한다.
 * - 주소 칸: 후보 주소. 한글 도메인은 한글로(다른 주소 칸과 같은 모양. 서버가 같은 punycode로 바꾼다)
 * - 이름 칸: **비었거나 앞서 자동으로 채운 그대로일 때만** 후보 제목으로 바꾼다. 사용자가 쓴 이름은 두고,
 *   자동으로 채운 이름은 다른 후보를 고르면 그 후보를 따라간다(제목이 없는 후보면 비운다)
 */
export function pickFeed(feed: DiscoveredFeed, state: FeedPickState): FeedPickState {
  const url = toDisplayUrl(feed.url)
  const followsPick = state.name.trim() === '' || state.name === state.autoName
  if (!followsPick) return { url, name: state.name, autoName: null }
  const name = feed.title ?? ''
  return { url, name, autoName: feed.title }
}

/** 고른 뒤 안내 (화면 낭독기). 이름을 바꿨으면 그것도 알린다 */
export function pickMessage(feed: DiscoveredFeed, nameChanged: boolean): string {
  const base = `'${feedLabel(feed)}' 피드 주소를 주소 칸에 넣었습니다.`
  return nameChanged ? `${base} 이름도 채웠습니다.` : base
}
