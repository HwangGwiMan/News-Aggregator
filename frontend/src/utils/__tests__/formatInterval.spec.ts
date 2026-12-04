import { describe, expect, it } from 'vitest'
import { formatInterval } from '../formatInterval'

describe('formatInterval', () => {
  it.each([
    [5, '5분'],
    [30, '30분'],
    [60, '1시간'],
    [90, '1시간 30분'],
    [720, '12시간'],
    [1440, '1일'],
    [1439, '23시간 59분'],
  ])('%i분 → %s', (minutes, expected) => {
    expect(formatInterval(minutes)).toBe(expected)
  })
})
