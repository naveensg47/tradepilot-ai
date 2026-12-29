import { describe, expect, it } from 'vitest'
import { fromChartTime, toChartTime } from './chartTime'

describe('chart time (ADR-0172)', () => {
  it('reads as India time when written as UTC, with the day changing at midnight in India', () => {
    const at = Date.parse('2026-12-28T18:30:00Z') / 1000
    expect(new Date(toChartTime(at) * 1000).toISOString()).toBe('2026-12-29T00:00:00.000Z')
  })

  it('gives the real time back', () => {
    expect(fromChartTime(toChartTime(1_800_000_000))).toBe(1_800_000_000)
  })
})
