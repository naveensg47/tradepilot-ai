import { describe, expect, it } from 'vitest'
import type { DecisionSummary } from '../api/insightsTypes'
import { CHECK_LABELS, rightNow } from './whyNoTrades'

/** A skipped decision with a reason and its detail. */
function skipped(symbol: string, skipReason: string, headline: string): DecisionSummary {
  return {
    id: 1,
    symbol,
    timeframe: '5m',
    candleOpenTime: '2026-12-11T02:55:00Z',
    decidedAt: '2026-12-11T03:00:02Z',
    outcome: 'SKIPPED',
    regime: null,
    skipReason,
    headline,
    direction: null,
    conviction: null,
    entry: null,
    stop: null,
    target1: null,
    target2: null,
    target3: null,
    rewardToRisk: null,
    signalStatus: null,
    resultR: null,
    aiSummary: null,
    resultUsd: null,
  }
}

describe('rightNow', () => {
  it('says the market is quiet when the newest decision waited for busy hours', () => {
    const quiet =
      'Market is quiet right now (outside London and New York hours). Scalps wait for busy hours; London opens in 5 h'
    const decisions = [
      skipped('BTCUSD', 'MARKET_QUIET', quiet),
      skipped('BTCUSD', 'NO_CODE_SETUP', 'older'),
    ]

    expect(rightNow(decisions, 'BTCUSD')).toBe(quiet)
  })

  it('stays silent when the newest decision was about the chart itself', () => {
    expect(rightNow([skipped('BTCUSD', 'NO_CODE_SETUP', 'No setup')], 'BTCUSD')).toBeNull()
    expect(rightNow([], 'XAUTUSD')).toBeNull()
  })

  it('says a closed market is closed, whatever the last read was', () => {
    const closed = { symbol: 'BTCUSD', reason: '', holiday: 'Christmas Day', reopensAt: null }
    const last = [skipped('BTCUSD', 'NO_CODE_SETUP', 'No setup')]
    expect(rightNow(last, 'BTCUSD', [closed])).toContain('closed for Christmas Day')
    expect(rightNow(last, 'XAUTUSD', [closed])).toBeNull()
  })
})

describe('CHECK_LABELS', () => {
  it('names the shared risk veto in plain words', () => {
    expect(CHECK_LABELS.SHARED_RISK).toBe('Same bet as an open trade (shared risk used up)')
    expect(CHECK_LABELS.RISK_TOO_SMALL).toBe('Risk left after your limits rounds to 0%')
  })
})
