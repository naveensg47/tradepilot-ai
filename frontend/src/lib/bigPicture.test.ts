import { describe, expect, it } from 'vitest'
import { framesLine, plainFrames } from './bigPicture'

describe('big picture words', () => {
  it('spells out the candle sizes', () => {
    expect(plainFrames('1h up, 4h down')).toBe('1 hour up, 4 hours down')
    expect(plainFrames(null)).toBeNull()
  })

  it('builds the short line from a full reading', () => {
    expect(
      framesLine({
        overall: 'MIXED',
        frames: [
          { timeframe: '1h', trend: 'UP', close: 1, fastEma: 1, slowEma: 1, candles: 250 },
          { timeframe: '4h', trend: 'MIXED', close: 1, fastEma: 1, slowEma: 1, candles: 250 },
        ],
      }),
    ).toBe('1h up, 4h mixed')
  })
})
