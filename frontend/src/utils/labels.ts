import { CONTROL_CHARACTER } from './searchQuery'

/** 백엔드 SourceLabels와 같은 한도: 라벨 하나의 문자(코드 포인트) 수, 소스 하나의 라벨 수 */
export const MAX_LABEL_LENGTH = 30
export const MAX_LABELS_PER_SOURCE = 10

/** 유니코드 공백 전체. 서버의 Java `\p{IsWhite_Space}`와 같은 집합 */
const WHITESPACE = /\p{White_Space}+/gu

/**
 * 라벨 하나를 서버와 같이 정리한다: 공백을 하나로 줄이고 앞뒤를 지운다.
 * 앞뒤 지우기에 `trim()`을 쓰지 않는다: `trim()`은 U+FEFF처럼 유니코드 공백이 아닌 글자도 지워 서버와 결과가 달라진다.
 * (반대로 서버의 Java `strip()`은 U+001C~001F도 지우는데, 여기서는 남겨서 제어 문자로 거른다. 보내지 않을 뿐이라 서버보다 조금 엄격할 뿐이다)
 */
export function normalizeLabel(label: string): string {
  return label.replace(WHITESPACE, ' ').replace(/^ /, '').replace(/ $/, '')
}

/** 정리한 라벨 하나가 서버 규칙(400)에 맞지 않는 이유. 맞으면 null */
export function labelError(normalized: string): string | null {
  if (normalized === '') return '빈 라벨은 쓸 수 없습니다.'
  if (CONTROL_CHARACTER.test(normalized)) {
    return '라벨에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다.'
  }
  // length는 UTF-16 단위라 이모지를 2로 센다. 서버(코드 포인트)와 맞추려고 글자로 나눠 센다.
  const length = [...normalized].length
  if (length > MAX_LABEL_LENGTH) {
    return `라벨은 ${MAX_LABEL_LENGTH}자까지 쓸 수 있습니다. (지금 ${length}자)`
  }
  return null
}

/** 라벨 목록을 정리하고 같은 이름을 하나로 (처음 나온 순서 유지, 서버 normalizeAll과 같음) */
export function normalizeLabels(labels: readonly string[]): string[] {
  return [...new Set(labels.map(normalizeLabel))]
}

/**
 * 두 라벨 목록이 같은지. 순서는 보지 않는다 (서버는 이름순으로 돌려주고, 화면은 붙인 순서로 둔다).
 * 수정 화면은 바뀌었을 때만 labels를 보낸다.
 */
export function sameLabels(a: readonly string[], b: readonly string[]): boolean {
  const left = new Set(normalizeLabels(a))
  const right = new Set(normalizeLabels(b))
  return left.size === right.size && [...left].every((label) => right.has(label))
}

/**
 * 대소문자만 다른 기존 라벨. 없으면 null.
 * 서버는 대소문자를 구분해("AI" ≠ "ai") 다른 라벨이 되므로, 같은 뜻의 이름이 둘로 갈리지 않게 알려 준다.
 */
export function caseVariantOf(label: string, existing: readonly string[]): string | null {
  const lower = label.toLowerCase()
  return existing.find((name) => name !== label && name.toLowerCase() === lower) ?? null
}
