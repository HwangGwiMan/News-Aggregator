import { describe, expect, it } from 'vitest'
import { formatDateTime } from '../formatTime'

describe('formatDateTime', () => {
  it('UTC 시각을 주어진 시간대로 바꿔 한국어 형식으로 보여 준다', () => {
    expect(formatDateTime('2026-12-04T01:00:00Z', 'Asia/Seoul')).toBe('2026. 12. 4. 오전 10:00')
    expect(formatDateTime('2026-12-04T01:00:00Z', 'UTC')).toBe('2026. 12. 4. 오전 1:00')
  })

  it('시간대를 바꾸면 날짜가 넘어갈 수 있다', () => {
    // UTC로는 3일 밤이지만 서울은 이미 4일
    expect(formatDateTime('2026-12-03T15:30:00Z', 'Asia/Seoul')).toBe('2026. 12. 4. 오전 12:30')
  })

  it('마이크로초까지 있는 서버 시각도 읽는다', () => {
    expect(formatDateTime('2026-12-04T01:00:00.123456Z', 'UTC')).toBe('2026. 12. 4. 오전 1:00')
  })
})
