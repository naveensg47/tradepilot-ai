import { describe, expect, it } from 'vitest'
import type { WhyNoTrades } from '../api/autopilotTypes'
import type { DecisionSummary } from '../api/insightsTypes'
import { CHECK_LABELS, firstBlocker, rightNow } from './whyNoTrades'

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

describe('firstBlocker', () => {
  /** A report with this many trade ideas and these check results. */
  function report(ideas: number, checks: Record<string, number>): WhyNoTrades {
    return {
      since: '2026-12-25T04:15:00Z',
      hours: 72,
      outcomes: [{ symbol: 'XAUTUSD', result: 'SIGNAL', count: ideas, avgAiLatencyMs: null }],
      checks,
      tradingMode: 'EXCHANGE',
      exchangeBlocker: null,
      styles: {},
      aiSpentToday: 0,
      aiDollarsPerDay: 10,
    }
  }

  it('names every reason that stopped the only idea, and where the score limit is', () => {
    expect(firstBlocker(report(1, { LOW_SCORE: 1, PAUSED: 1 }))).toBe(
      '1 trade idea was found, but the safety checks stopped it: Checklist score too low; Paused. Your minimum signal score is under Settings › Discipline.',
    )
  })

  it('names only the most common reason of several ideas', () => {
    expect(firstBlocker(report(3, { LOW_SCORE: 1, PAUSED: 2 }))).toBe(
      '3 trade ideas were found, but the safety checks stopped them: Paused.',
    )
  })

  it('stays silent once an idea passed', () => {
    expect(firstBlocker(report(2, { LOW_SCORE: 1, ALLOWED: 1 }))).toBeNull()
  })
})

describe('CHECK_LABELS', () => {
  it('names the shared risk veto in plain words', () => {
    expect(CHECK_LABELS.SHARED_RISK).toBe('Same bet as an open trade (shared risk used up)')
    expect(CHECK_LABELS.RISK_TOO_SMALL).toBe('Risk left after your limits rounds to 0%')
  })
})
