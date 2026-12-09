import type { ItemResponse } from '@/api/types'

/** 정렬에 쓰는 기사 값 */
export type ItemOrderKey = Pick<ItemResponse, 'displayAt' | 'id'>

/** 초 단위까지의 시각과 소수 부분. 시간대 표시(Z, +09:00)는 초 부분과 함께 읽는다 */
const INSTANT = /^(.+T\d{2}:\d{2}:\d{2})(?:\.(\d{1,9}))?(Z|[+-]\d{2}:\d{2})$/u

/**
 * ISO-8601 시각을 나노초 정밀도로 비교할 수 있는 [초까지의 밀리초, 소수 9자리]로 읽는다. 읽지 못하면 null.
 * 서버 시각은 마이크로초까지 오는데 Date는 밀리초까지만 읽어, 1ms 안에서 다른 두 시각을 같다고 본다.
 */
function parseInstant(text: string): [number, string] | null {
  const match = INSTANT.exec(text)
  if (!match) return null
  const seconds = Date.parse(`${match[1]}${match[3]}`)
  if (Number.isNaN(seconds)) return null
  return [seconds, (match[2] ?? '').padEnd(9, '0')]
}

/** 두 시각을 비교한다. a가 늦으면 양수. 하나라도 읽지 못하면 0(같다고 보고 id로 가른다) */
function compareInstant(a: string, b: string): number {
  const x = parseInstant(a)
  const y = parseInstant(b)
  if (!x || !y) return 0
  if (x[0] !== y[0]) return x[0] - y[0]
  // 소수 부분은 같은 길이(9자리) 숫자라 글자 비교가 곧 크기 비교다
  return x[1] < y[1] ? -1 : x[1] > y[1] ? 1 : 0
}

/**
 * 서버의 기사 목록 순서(표시 시각 최신순, 같으면 id 큰 것 먼저)로 비교한다.
 * a가 b보다 앞(더 새 기사)이면 음수, 뒤면 양수, 같은 기사면 0
 */
export function compareItemOrder(a: ItemOrderKey, b: ItemOrderKey): number {
  const byTime = compareInstant(b.displayAt, a.displayAt)
  if (byTime !== 0) return byTime
  return b.id - a.id
}
