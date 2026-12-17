import { describe, expect, it } from 'vitest'
import type { MarketRadar } from '../api/types'
import { ageSeconds, framesLine, setupTitle, trustLine } from './radar'

const base: MarketRadar = {
  symbol: 'XAUTUSD',
  at: '2026-12-17T09:07:30Z',
  frames: [
    { timeframe: '1m', bars: 240, structure: 'rising', readable: true, missing: [] },
    { timeframe: '3m', bars: 80, structure: 'rising', readable: true, missing: [] },
    { timeframe: '5m', bars: 120, structure: 'rising', readable: true, missing: [] },
  ],
  setups: [],
  mixed: false,
  complete: true,
}

describe('radar helpers', () => {
  it('names a setup side first', () => {
    expect(
      setupTitle({
        direction: 'SHORT',
        kind: 'LIQUIDITY_SWEEP',
        timeframes: ['1m'],
        stop: '1',
        target: null,
        reason: 'r',
      }),
    ).toBe('Sell · Stop sweep')
  })

  it('lists the sizes in words', () => {
    expect(framesLine(['5m'])).toBe('seen on 5m')
    expect(framesLine(['1m', '3m', '5m'])).toBe('seen on 1m, 3m and 5m')
  })

  it('says how far to trust the view', () => {
    expect(trustLine(base)).toMatch(/closed candles only/)
    expect(trustLine({ ...base, mixed: true })).toMatch(/disagree/)
    expect(trustLine({ ...base, complete: false })).toMatch(/missing/)
    const unread = {
      ...base,
      complete: false,
      frames: base.frames.map((f) => (f.timeframe === '3m' ? { ...f, readable: false } : f)),
    }
    expect(trustLine(unread)).toBe('Not enough data to read 3m; see the notes below.')
  })

  it('never shows a negative age', () => {
    expect(ageSeconds('2026-12-17T09:07:30Z', Date.parse('2026-12-17T09:07:40Z'))).toBe(10)
    expect(ageSeconds('2026-12-17T09:07:30Z', Date.parse('2026-12-17T09:07:00Z'))).toBe(0)
  })
})
