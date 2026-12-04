import { describe, expect, it } from 'vitest'
import { isFetchDue, sourceStatus, sourceStatusLabel } from '../sourceStatus'
import { source } from '@/__tests__/support'

describe('sourceStatus', () => {
  it('꺼져 있으면 실패 기록이 있어도 "꺼짐"', () => {
    const s = source(1, '뉴스', false, { consecutiveFailures: 2 })
    expect(sourceStatus(s)).toBe('disabled')
    expect(sourceStatusLabel(s)).toBe('꺼짐')
  })

  it('연속 실패 중이면 횟수를 함께 보여 준다', () => {
    const s = source(1, '뉴스', true, {
      consecutiveFailures: 2,
      lastFetchedAt: '2026-12-04T01:00:00Z',
    })
    expect(sourceStatus(s)).toBe('failing')
    expect(sourceStatusLabel(s)).toBe('실패 중 (2회 연속)')
  })

  it('아직 수집한 적 없으면 "수집 대기", 마지막 수집이 성공했으면 "정상"', () => {
    expect(sourceStatusLabel(source(1, '뉴스'))).toBe('수집 대기')
    expect(
      sourceStatusLabel(source(1, '뉴스', true, { lastFetchedAt: '2026-12-04T01:00:00Z' })),
    ).toBe('정상')
  })
})

describe('isFetchDue', () => {
  const now = Date.parse('2026-12-04T02:00:00Z')

  it('켜져 있고 다음 수집 시각이 지났거나 지금이면 곧 수집된다', () => {
    expect(isFetchDue(source(1, 'a', true, { nextFetchAt: '2026-12-04T01:59:00Z' }), now)).toBe(
      true,
    )
    expect(isFetchDue(source(1, 'a', true, { nextFetchAt: '2026-12-04T02:00:00Z' }), now)).toBe(
      true,
    )
  })

  it('다음 수집 시각이 아직이면 아니다', () => {
    expect(isFetchDue(source(1, 'a', true, { nextFetchAt: '2026-12-04T02:00:01Z' }), now)).toBe(
      false,
    )
  })

  it('꺼진 소스는 시각이 지났어도 수집하지 않는다', () => {
    expect(isFetchDue(source(1, 'a', false, { nextFetchAt: '2026-12-04T01:00:00Z' }), now)).toBe(
      false,
    )
  })
})
