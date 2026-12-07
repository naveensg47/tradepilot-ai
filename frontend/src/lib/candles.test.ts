import { describe, expect, it } from 'vitest'
import { applyTick, bucketStart, ema, isLiveUpdate, toBars, type Bar } from './candles'

const bar = (time: number, close: number): Bar => ({
  time,
  open: close,
  high: close,
  low: close,
  close,
  volume: 1,
})

describe('toBars', () => {
  it('parses decimal strings and drops malformed candles', () => {
    const bars = toBars([
      { time: 3600, open: '1.5', high: '2', low: '1', close: '1.75', volume: '10' },
      { time: 7200, open: 'x', high: '2', low: '1', close: '1', volume: '1' },
    ])
    expect(bars).toEqual([{ time: 3600, open: 1.5, high: 2, low: 1, close: 1.75, volume: 10 }])
  })
})

describe('bucketStart', () => {
  it('finds the candle a moment belongs to', () => {
    expect(bucketStart(3600 + 47 * 60, '1h')).toBe(3600)
    expect(bucketStart(86_400 * 3 + 5, '1d')).toBe(86_400 * 3)
    expect(bucketStart(601, '5m')).toBe(600)
  })
})

describe('applyTick', () => {
  const bars = [bar(0, 100), bar(3600, 110)]

  it('stretches the newest candle', () => {
    const next = applyTick(bars, 115, 3600 + 60, '1h')
    expect(next.at(-1)).toMatchObject({ time: 3600, high: 115, low: 110, close: 115 })
    expect(applyTick(next, 105, 3600 + 120, '1h').at(-1)).toMatchObject({
      high: 115,
      low: 105,
      close: 105,
    })
  })

  it('opens a new candle at the previous close', () => {
    const next = applyTick(bars, 112, 7200 + 5, '1h')
    expect(next).toHaveLength(3)
    expect(next.at(-1)).toEqual({
      time: 7200,
      open: 110,
      high: 112,
      low: 110,
      close: 112,
      volume: 0,
    })
  })

  it('ignores old ticks and repeats', () => {
    expect(applyTick(bars, 999, 10, '1h')).toBe(bars)
    expect(applyTick(bars, 110, 3700, '1h')).toBe(bars)
    expect(applyTick([], 1, 1, '1h')).toEqual([])
  })
})

describe('ema', () => {
  it('seeds with the simple average, then smooths', () => {
    const bars = [1, 2, 3, 4, 5].map((c, i) => bar(i * 60, c))
    const points = ema(bars, 3)
    expect(points.map((p) => p.time)).toEqual([120, 180, 240])
    expect(points[0].value).toBe(2)
    expect(points[1].value).toBeCloseTo(3)
    expect(points[2].value).toBeCloseTo(4)
  })

  it('needs at least one period of bars', () => {
    expect(ema([bar(0, 1)], 3)).toEqual([])
  })
})

describe('isLiveUpdate', () => {
  const bars = [bar(0, 1), bar(60, 2), bar(120, 3)]

  it('recognises a changed or added newest bar', () => {
    const sameBucket = [...bars.slice(0, 2), { ...bars[2], close: 4 }]
    expect(isLiveUpdate(bars, sameBucket)).toBe(true)
    expect(isLiveUpdate(bars, [...bars, bar(180, 5)])).toBe(true)
  })

  it('needs a full redraw for new history', () => {
    expect(isLiveUpdate([], bars)).toBe(false)
    expect(
      isLiveUpdate(
        bars,
        bars.map((b) => ({ ...b })),
      ),
    ).toBe(false)
    expect(isLiveUpdate(bars, [...bars, bar(180, 5), bar(240, 6)])).toBe(false)
  })
})
