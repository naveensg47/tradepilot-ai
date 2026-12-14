import { describe, expect, it } from 'vitest'
import type { TrackerEvent } from '../api/insightsTypes'
import { callEndTime, callWindow, stepMarkers } from './callReplay'
import type { Bar } from './candles'

/** 100 fifteen-minute bars starting at t=0. */
const bars: Bar[] = Array.from({ length: 100 }, (_, i) => ({
  time: i * 900,
  open: 1,
  high: 2,
  low: 0,
  close: 1,
  volume: 1,
}))

const step = (type: TrackerEvent['type'], sec: number): TrackerEvent => ({
  type,
  price: '3700',
  at: new Date(sec * 1000).toISOString(),
  source: 'LIVE',
})

describe('callWindow', () => {
  it('shows context before the call through the end plus a few candles', () => {
    const w = callWindow(bars, 50 * 900, 60 * 900, 10, 3)!
    expect(w[0].time).toBe(40 * 900)
    expect(w.at(-1)!.time).toBe(63 * 900)
  })

  it('runs to the newest candle while the call is open', () => {
    const w = callWindow(bars, 50 * 900, null, 10)!
    expect(w.at(-1)!.time).toBe(99 * 900)
  })

  it('gives nothing when the call is older than the loaded history', () => {
    expect(callWindow(bars.slice(20), 5 * 900, null)).toBeNull()
  })
})

describe('callEndTime', () => {
  it('is the final step, or null while running', () => {
    expect(callEndTime([step('ACTIVATED', 100)])).toBeNull()
    expect(callEndTime([step('ACTIVATED', 100), step('STOPPED', 900)])).toBe(900)
  })
})

describe('stepMarkers', () => {
  it('puts each step on its candle with plain text', () => {
    const m = stepMarkers([step('TARGET1', 1000)], '15m', (p) => p)
    expect(m).toEqual([{ time: 900, kind: 'step', text: 'Target 1 hit at 3700' }])
  })
})
