import { describe, expect, it } from 'vitest'
import { sourceStatus, sourceStatusLabel } from '../sourceStatus'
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
