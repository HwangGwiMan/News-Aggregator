import type { LocationQuery } from 'vue-router'
import { normalizeLabel } from './labels'
import { parseFlag } from './query'
import { normalizeSearchQuery, queryText } from './searchQuery'

/** 탭 제목 뒤에 붙는 앱 이름 (index.html의 <title>과 같음) */
export const APP_NAME = 'News Aggregator'

/** 제목에 넣는 검색어·라벨의 최대 길이(문자 수). 넘으면 자르고 "…"를 붙인다 */
export const MAX_TITLE_PART_LENGTH = 30

const CONTROL_CHARACTERS = /\p{Cc}/gu

/** 탭 제목: "화면 · News Aggregator". 화면 제목이 없으면 앱 이름만 */
export function documentTitle(title: string | undefined): string {
  return title ? `${title} · ${APP_NAME}` : APP_NAME
}

/**
 * 기사 목록의 화면 제목. 주소의 검색어·라벨·즐겨찾기를 넣어 탭과 방문 기록에서 구분되게 한다.
 * 예: "기사", "'경제' 검색 · 기사", "'경제' 검색 · 'AI' 라벨 · 즐겨찾기 · 기사"
 *
 * 값은 주소에서 읽으므로 받기 전과 후가 같다(소스 이름처럼 API로 받아야 아는 값은 넣지 않는다).
 * 서버가 거절할 값(한도를 넘은 검색어 등)도 화면에 그대로 남아 있으므로 제목에 넣는다.
 */
export function itemsTitle(query: LocationQuery): string {
  const search = normalizeSearchQuery(queryText(query.q))
  const label = normalizeLabel(queryText(query.label))
  return [
    search === null ? null : `${quote(search)} 검색`,
    label === '' ? null : `${quote(label)} 라벨`,
    parseFlag(query.bookmarked) ? '즐겨찾기' : null,
    '기사',
  ]
    .filter((part) => part !== null)
    .join(' · ')
}

/**
 * 주소에서 온 글을 제목에 넣을 모양으로. document.title은 HTML로 해석되지 않으므로 이스케이프는 필요 없다.
 * 보이지 않는 제어 문자는 빼고, 길면 자른다(탭과 방문 기록에서 앞부분만 보이므로).
 */
function quote(text: string): string {
  const chars = [...text.replace(CONTROL_CHARACTERS, '')]
  const clipped =
    chars.length > MAX_TITLE_PART_LENGTH
      ? `${chars.slice(0, MAX_TITLE_PART_LENGTH).join('')}…`
      : chars.join('')
  return `'${clipped}'`
}
