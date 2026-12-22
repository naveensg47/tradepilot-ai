import { describe, expect, it } from 'vitest'
import type { Bar } from './candles'
import { dayChangePct } from './dayChange'

/** Hourly candles that open at 100 and end at the given close. */
const hours = (count: number, close: number): Bar[] =>
  Array.from({ length: count }, (_, i) => ({
    time: i * 3600,
    open: 100,
    high: 200,
    low: 50,
    close: i === count - 1 ? close : 100,
    volume: 1,
  }))

describe('dayChangePct', () => {
  it('compares the newest price with the candle 24 hours before it', () => {
    expect(dayChangePct(hours(25, 102))).toBeCloseTo(2)
    expect(dayChangePct(hours(40, 97))).toBeCloseTo(-3)
  })

  it('says nothing when the history is shorter than a day or has a gap there', () => {
    expect(dayChangePct([])).toBeNull()
    expect(dayChangePct(hours(10, 102))).toBeNull()
    expect(dayChangePct(hours(25, 102).slice(1))).toBeNull()
  })
})
