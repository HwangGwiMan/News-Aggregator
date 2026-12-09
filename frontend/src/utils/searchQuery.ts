import type { LocationQueryValue } from 'vue-router'

/** 백엔드 SearchTerms와 같은 한도: 단어 사이 공백을 하나로 줄인 길이(문자 수), 단어 수 */
export const MAX_SEARCH_LENGTH = 100
export const MAX_SEARCH_WORDS = 5

/**
 * 유니코드 공백 전체(줄 바꿈 없는 공백 U+00A0, 전각 공백 U+3000 포함).
 * 백엔드의 Java `\p{IsWhite_Space}`와 같은 문자 집합이라 단어를 똑같이 나눈다.
 */
const WHITESPACE = /\p{White_Space}+/u

/** 제어 문자 (서버 ControlCharacters의 `\p{Cc}`와 같은 집합) */
export const CONTROL_CHARACTER = /\p{Cc}/u

/** 검색어를 단어로 나눈다. 빈 단어는 버리고 같은 단어는 한 번만 (서버와 같은 순서·규칙) */
export function searchWords(query: string): string[] {
  return [...new Set(query.split(WHITESPACE).filter((word) => word !== ''))]
}

/**
 * 주소와 요청에 쓸 모양: 단어를 공백 하나로 이은 것. 공백뿐이면 null(= 검색하지 않음).
 * 서버도 같은 정리를 하므로 결과는 같고, 주소가 `?q=경제%20%20금리`처럼 지저분해지지 않는다.
 */
export function normalizeSearchQuery(query: string): string | null {
  const words = searchWords(query)
  return words.length === 0 ? null : words.join(' ')
}

/**
 * 서버가 400으로 거절할 검색어면 그 이유, 아니면 null.
 * 길이는 문자(코드 포인트) 수로 센다. `maxlength`나 `length`는 UTF-16 단위라 이모지 하나를 2로 센다.
 */
export function searchQueryError(query: string): string | null {
  const words = searchWords(query)
  // 탭·줄 바꿈은 공백이라 단어 구분자로 쓰이고, 남은 제어 문자(NUL 등)만 걸린다 (서버 SearchTerms와 같음)
  if (words.some((word) => CONTROL_CHARACTER.test(word))) {
    return '검색어에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다.'
  }
  if (words.length > MAX_SEARCH_WORDS) {
    return `검색어는 ${MAX_SEARCH_WORDS}단어까지 넣을 수 있습니다. (지금 ${words.length}단어)`
  }
  const length = [...words.join(' ')].length
  if (length > MAX_SEARCH_LENGTH) {
    return `검색어는 ${MAX_SEARCH_LENGTH}자까지 넣을 수 있습니다. (지금 ${length}자)`
  }
  return null
}

/** 주소의 `?q=` 값. 여러 번 오면 첫 번째, 없으면 '' */
export function queryText(value: LocationQueryValue | LocationQueryValue[] | undefined): string {
  const first = Array.isArray(value) ? value[0] : value
  return typeof first === 'string' ? first : ''
}
