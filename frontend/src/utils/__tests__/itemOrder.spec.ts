import { describe, expect, it } from 'vitest'
import { compareItemOrder } from '../itemOrder'

const at = (displayAt: string, id: number) => ({ displayAt, id })

describe('compareItemOrder', () => {
  it('표시 시각이 늦은 기사가 앞이다', () => {
    expect(
      compareItemOrder(at('2026-12-04T02:00:00Z', 1), at('2026-12-04T01:00:00Z', 9)),
    ).toBeLessThan(0)
    expect(
      compareItemOrder(at('2026-12-04T01:00:00Z', 9), at('2026-12-04T02:00:00Z', 1)),
    ).toBeGreaterThan(0)
  })

  it('표시 시각이 같으면 id가 큰 기사가 앞이고, 같은 기사는 0', () => {
    expect(
      compareItemOrder(at('2026-12-04T01:00:00Z', 5), at('2026-12-04T01:00:00Z', 4)),
    ).toBeLessThan(0)
    expect(
      compareItemOrder(at('2026-12-04T01:00:00Z', 4), at('2026-12-04T01:00:00Z', 5)),
    ).toBeGreaterThan(0)
    expect(compareItemOrder(at('2026-12-04T01:00:00Z', 4), at('2026-12-04T01:00:00Z', 4))).toBe(0)
  })

  it('1밀리초 안에서 다른 시각도 마이크로초까지 비교한다 (Date는 밀리초까지만 읽음)', () => {
    // id로만 가르면 반대 결과가 나오는 쌍
    expect(
      compareItemOrder(at('2026-12-04T01:00:00.123457Z', 1), at('2026-12-04T01:00:00.123456Z', 2)),
    ).toBeLessThan(0)
  })

  it('소수 자릿수가 달라도 같은 값으로 읽는다', () => {
    // Java Instant는 끝의 0을 3자리 단위로 줄여 보낸다 (.1 = .100 = .100000)
    expect(
      compareItemOrder(at('2026-12-04T01:00:00.1Z', 4), at('2026-12-04T01:00:00.100000Z', 4)),
    ).toBe(0)
    expect(
      compareItemOrder(at('2026-12-04T01:00:00.12Z', 1), at('2026-12-04T01:00:00.1Z', 2)),
    ).toBeLessThan(0)
    expect(
      compareItemOrder(at('2026-12-04T01:00:00.000001Z', 1), at('2026-12-04T01:00:00Z', 2)),
    ).toBeLessThan(0)
  })

  it('시간대 표시가 달라도 같은 순간이면 같다', () => {
    expect(
      compareItemOrder(at('2026-12-04T10:00:00+09:00', 4), at('2026-12-04T01:00:00Z', 4)),
    ).toBe(0)
  })

  it('읽을 수 없는 시각이면 id로 가른다', () => {
    expect(compareItemOrder(at('알 수 없음', 5), at('2026-12-04T01:00:00Z', 4))).toBeLessThan(0)
  })
})
