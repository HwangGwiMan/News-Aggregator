import { describe, expect, it } from 'vitest'
import { formatWait } from '../formatWait'

describe('formatWait', () => {
  it.each([
    [0, '1초'],
    [30, '30초'],
    [59, '59초'],
    [60, '약 1분'],
    [61, '약 2분'],
    [840, '약 14분'],
    [900, '약 15분'],
  ])('%i초 → %s', (seconds, expected) => {
    expect(formatWait(seconds)).toBe(expected)
  })
})
