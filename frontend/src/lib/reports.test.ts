import { describe, expect, it } from 'vitest'
import type { PerformanceReport } from '../api/reportsTypes'
import {
  equityPath,
  feeWaterfall,
  groupsReconcile,
  headline,
  marketKindLabel,
  profitFactorLabel,
  provenanceLine,
  sampleWarning,
  sideLabel,
  streakLabel,
} from './reports'

describe('reports', () => {
  it('names sides and kinds of market in plain words (U08)', () => {
    expect(sideLabel('LONG')).toBe('Buys')
    expect(sideLabel('SHORT')).toBe('Sells')
    expect(marketKindLabel('CHAOTIC')).toBe('Choppy')
    expect(marketKindLabel('UNKNOWN')).toBe('Not recorded')
    expect(marketKindLabel('SOMETHING_NEW')).toBe('SOMETHING_NEW')
  })

  it('checks that a split adds up to the total', () => {
    const line = { key: 'LONG', trades: 3, wins: 1, winRatePct: 33.3, netPnl: 1, expectancy: 0.33 }
    const rows = [line, { ...line, key: 'SHORT', trades: 2 }]
    const total = { trades: 5, wins: 2, netPnl: 2 }
    expect(groupsReconcile(rows, total)).toBe(true)
    expect(groupsReconcile([line], total)).toBe(false)
    expect(groupsReconcile(rows, { ...total, wins: 1 })).toBe(false)
    expect(groupsReconcile(rows, { ...total, netPnl: 2.01 })).toBe(false)
    expect(groupsReconcile([line, { ...line, trades: 2 }], total)).toBe(false)
  })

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
    expect(headline({ trades: 5, expectancy: 4, feesUnknown: 0 } as PerformanceReport)).toBe(
      '5 trades, made $4.00 per trade on average after fees.',
    )
    expect(headline({ trades: 1, expectancy: -2.5, feesUnknown: 0 } as PerformanceReport)).toBe(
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

describe('report provenance and fees (U08)', () => {
  const base = {
    trades: 12,
    netPnl: 40,
    fees: 10,
    since: null,
    feesUnknown: 0,
  } as unknown as PerformanceReport

  it('names the source and warns on a small sample', () => {
    expect(provenanceLine({ ...base, feesUnknown: 1 })).toContain('Some fees are missing')
    expect(provenanceLine({ ...base, feesUnknown: undefined })).toContain(
      'Fee coverage unavailable',
    )
    expect(provenanceLine(base)).toMatch(/^From 12 closed trades the autopilot sent to Delta/)
    expect(sampleWarning(12)).toMatch(/Small sample: 12 trades/)
    expect(sampleWarning(40)).toBeNull()
    expect(sampleWarning(0)).toBeNull()
  })

  it('builds before fees, fees and after fees, and says when fees are unknown', () => {
    expect(feeWaterfall(base)?.steps.map((s) => s.value)).toEqual([50, -10, 40])
    expect(feeWaterfall(base)?.note).toBeNull()
    expect(feeWaterfall({ ...base, feesUnknown: 2 })?.note).toMatch(/2 trades are not known/)
    expect(feeWaterfall({ ...base, trades: 0 })).toBeNull()
  })
})
