import { describe, expect, it } from 'vitest'
import type { PerformanceReport } from '../api/reportsTypes'
import { equityPath, headline, profitFactorLabel, streakLabel } from './reports'

describe('reports', () => {
  it('labels the profit factor in plain words', () => {
    expect(profitFactorLabel(null, 0)).toBe('No trades yet')
    expect(profitFactorLabel(null, 3)).toBe('No losing trades yet')
    expect(profitFactorLabel(0.8, 5)).toBe('Losing more than winning')
    expect(profitFactorLabel(1.2, 5)).toBe('Slightly profitable')
    expect(profitFactorLabel(1.8, 5)).toBe('Healthy')
  })

  it('describes streaks', () => {
    expect(streakLabel(0)).toBe('No trades yet')
    expect(streakLabel(1)).toBe('1 win in a row')
    expect(streakLabel(-3)).toBe('3 losses in a row')
  })

  it('summarises the period', () => {
    expect(headline({ trades: 0 } as PerformanceReport)).toBe(
      'No closed trades in this period yet.',
    )
    expect(headline({ trades: 5, expectancy: 4 } as PerformanceReport)).toBe(
      '5 trades, made $4.00 per trade on average after fees.',
    )
    expect(headline({ trades: 1, expectancy: -2.5 } as PerformanceReport)).toBe(
      '1 trade, lost $2.50 per trade on average after fees.',
    )
  })

  it('draws the curve from zero and places the zero line', () => {
    const { path, zeroY } = equityPath(
      [
        { at: 'a', tradeId: 1, cumulativePnl: 10 },
        { at: 'b', tradeId: 2, cumulativePnl: -10 },
      ],
      100,
      48,
    )
    expect(path).toBe('M0.0,24.0 L50.0,4.0 L100.0,44.0')
    expect(zeroY).toBe(24)
  })
})
