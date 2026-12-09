import { describe, expect, it } from 'vitest'
import type { BacktestMetrics, BacktestResult } from '../api/backtestTypes'
import {
  EMPTY_WHAT_IF,
  exitRows,
  feeWarning,
  signedDollars,
  signedR,
  skippedRows,
  toOverrides,
  verdict,
} from './backtest'

const METRICS: BacktestMetrics = {
  trades: 3,
  wins: 2,
  losses: 1,
  winRatePct: 66.67,
  startingEquity: 10000,
  endingEquity: 10300,
  netPnl: 300,
  fees: 30,
  returnPct: 3,
  maxDrawdownPct: 1,
  profitFactor: 2,
  averageR: 0.5,
  bestTrade: 200,
  worstTrade: -50,
  longestLosingStreak: 1,
  exitReasons: { STOP_LOSS: 1, TAKE_PROFIT: 2 },
}

describe('backtest phrases', () => {
  it('sums a run up in one sentence', () => {
    expect(verdict(METRICS)).toBe(
      'Made $300.00 (+3.0%) on $10,000.00 over 3 trades, after $30.00 in fees.',
    )
    expect(verdict({ ...METRICS, netPnl: -120, returnPct: -1.2, trades: 1 })).toBe(
      'Lost $120.00 (-1.2%) on $10,000.00 over 1 trade, after $30.00 in fees.',
    )
    expect(verdict({ ...METRICS, trades: 0 })).toMatch(/^No trades/)
  })

  it('warns only when fees take a large share of the profit', () => {
    expect(feeWarning(METRICS)).toBeNull()
    expect(feeWarning({ ...METRICS, netPnl: 50, fees: 150 })).toMatch(/^Fees took 75%/)
    expect(feeWarning({ ...METRICS, netPnl: -200, fees: 50 })).toMatch(/losing strategy/)
  })

  it('formats money and R with a sign', () => {
    expect(signedDollars(1234.5)).toBe('+$1,234.50')
    expect(signedDollars(-50)).toBe('-$50.00')
    expect(signedR(0.35)).toBe('+0.35R')
    expect(signedR(-1)).toBe('-1.00R')
    expect(signedR(null)).toBe('-')
  })

  it('lists skips and exits most common first, in plain words', () => {
    const result = {
      skipped: { COOLDOWN: 1, LOW_REWARD_TO_RISK: 5, NEW_RULE: 2 },
    } as unknown as BacktestResult
    expect(skippedRows(result)).toEqual([
      { label: 'Not enough room before the next price barrier', count: 5 },
      { label: 'NEW_RULE', count: 2 },
      { label: 'Break after losses in a row', count: 1 },
    ])
    expect(exitRows(METRICS)[0]).toEqual({ label: 'Take-profit hit', count: 2 })
  })

  it('sends only the what-if fields that were filled, share as a fraction', () => {
    expect(toOverrides(EMPTY_WHAT_IF)).toBeUndefined()
    expect(toOverrides({ ...EMPTY_WHAT_IF, partialPct: '25', riskPct: '0.25' })).toEqual({
      riskPct: 0.25,
      trailAtrMultiple: null,
      partialFraction: 0.25,
      timeStopBars: null,
      maxTradesPerDay: null,
      dailyLossPct: null,
    })
    expect(() => toOverrides({ ...EMPTY_WHAT_IF, timeStopBars: 'abc' })).toThrow(
      'Candles to reach target 1 must be a number.',
    )
  })
})
