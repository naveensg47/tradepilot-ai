import { describe, expect, it } from 'vitest'
import type { DecisionSummary } from '../api/insightsTypes'
import {
  assetName,
  confidenceLabel,
  decisionLevels,
  decisionMarkers,
  decisionTitle,
  plainHeadline,
  plainResult,
  signalOutcome,
  skipLabel,
  formatR,
} from './decisions'

const signal: DecisionSummary = {
  id: 7,
  symbol: 'BTCUSD',
  timeframe: '1h',
  candleOpenTime: '2026-12-07T10:00:00Z',
  decidedAt: '2026-12-07T11:00:05Z',
  outcome: 'SIGNAL',
  regime: 'TRENDING_UP',
  skipReason: null,
  headline: 'Pullback to EMA 20 in an uptrend',
  direction: 'LONG',
  conviction: 4,
  entry: '67000',
  stop: '66500',
  target1: '67500',
  target2: '68000',
  target3: '68500',
  rewardToRisk: '2.4',
  signalStatus: 'NEW',
  resultR: null,
  aiSummary: 'Buying: a dip in a steady uptrend.',
  resultUsd: null,
}

const skipped: DecisionSummary = {
  ...signal,
  id: 8,
  candleOpenTime: '2026-12-07T11:00:00Z',
  outcome: 'SKIPPED',
  skipReason: 'REGIME_CHAOTIC',
  direction: null,
  entry: null,
  stop: null,
  target1: null,
  target2: null,
  target3: null,
  signalStatus: null,
}

describe('decision helpers', () => {
  it('titles decisions in plain words', () => {
    expect(decisionTitle(signal)).toBe('Buy')
    expect(decisionTitle({ ...signal, direction: 'SHORT' })).toBe('Sell')
    expect(decisionTitle(skipped)).toBe('No trade')
  })

  it('names instruments in everyday words', () => {
    expect(assetName('BTCUSD')).toBe('Bitcoin')
    expect(assetName('XAUTUSD')).toBe('Gold')
    expect(assetName('SOLUSD')).toBe('SOLUSD')
  })

  it('writes a one-line plan a beginner can act on', () => {
    const price = (value: string | null) => value ?? '-'
    expect(plainHeadline(signal, price)).toBe(
      'Buy Bitcoin at 67000. Stop-loss 66500. Take profit 67500 to 68500.',
    )
    expect(plainHeadline(skipped, price)).toBe(
      'The market is too jumpy right now, so it stayed out.',
    )
    expect(plainHeadline({ ...skipped, skipReason: 'SOMETHING_NEW' }, price)).toBe('No trade.')
  })

  it('states results in money, not R', () => {
    expect(plainResult(null, null)).toBeNull()
    expect(plainResult('NEW', null)?.text).toBe('Waiting for the price to reach the entry')
    expect(plainResult('STOPPED', '-49.8')).toEqual({
      text: 'Stop-loss hit · lost $49.80',
      tone: 'loss',
    })
    expect(plainResult('TARGET_HIT', '149.40')).toEqual({
      text: 'All profit targets hit · won $149.40',
      tone: 'gain',
    })
    expect(plainResult('TIMED_OUT', '0')?.text).toBe('Closed after the time limit · broke even')
  })

  it('turns conviction into a word', () => {
    expect(confidenceLabel(4)).toBe('High')
    expect(confidenceLabel(null)).toBeNull()
  })

  it('marks signals, and skipped candles only when asked, on the chart timeframe', () => {
    const tenOClock = Date.parse('2026-12-07T10:00:00Z') / 1000
    expect(decisionMarkers([signal, skipped], '1h', false)).toEqual([
      { time: tenOClock, kind: 'long', text: 'AI buy call #7: Buying: a dip in a steady uptrend.' },
    ])
    const fourHour = decisionMarkers([signal, skipped], '4h', true)
    expect(fourHour.map((m) => m.time)).toEqual([
      Date.parse('2026-12-07T08:00:00Z') / 1000,
      Date.parse('2026-12-07T08:00:00Z') / 1000,
    ])
    expect(fourHour[1].kind).toBe('skip')
  })

  it('draws entry, stop and three targets for a signal only', () => {
    expect(decisionLevels(signal).map((l) => [l.title, l.price, l.kind])).toEqual([
      ['Entry #7', 67000, 'entry'],
      ['Stop #7', 66500, 'stop'],
      ['T1 #7', 67500, 'target'],
      ['T2 #7', 68000, 'target'],
      ['T3 #7', 68500, 'target'],
    ])
    expect(decisionLevels(skipped)).toEqual([])
  })
})

describe('signalOutcome', () => {
  it('describes the paper trade in plain words', () => {
    expect(signalOutcome(null, null)).toBeNull()
    expect(signalOutcome('ACTIVE', null)).toBe('Active')
    expect(signalOutcome('STOPPED', '-1.00')).toBe('Stopped · -1R')
    expect(signalOutcome('TARGET_HIT', '3.00')).toBe('Target 3 hit · +3R')
    expect(signalOutcome('EXPIRED', '0')).toBe('Expired (entry not reached)')
  })

  it('names the daily AI budget and a missing key instead of "AI offline"', () => {
    expect(
      skipLabel({
        skipReason: 'AI_UNAVAILABLE',
        headline: 'AI_BUDGET_EXHAUSTED: Daily AI budget of $5 used up ($5.01 spent)',
      }),
    ).toBe('The daily AI budget was used up, so no trade was considered.')
    expect(skipLabel({ skipReason: 'AI_UNAVAILABLE', headline: 'AI_DISABLED: No key' })).toBe(
      'No AI key is set up, so no trade was considered.',
    )
    expect(skipLabel({ skipReason: 'AI_UNAVAILABLE', headline: 'AI_ERROR: 500' })).toBe(
      'The AI was offline, so no trade was considered.',
    )
  })

  it('rounds R to two decimals for display (R09 stores six)', () => {
    expect(formatR('0.333333')).toBe('+0.33R')
    expect(formatR('-1')).toBe('-1R')
    expect(formatR('0')).toBe('0R')
    expect(signalOutcome('STOPPED', '-0.666667')).toBe('Stopped · -0.67R')
  })

  it('explains a late candle in plain words (R08)', () => {
    expect(skipLabel({ skipReason: 'LATE_CLOSE', headline: null })).toBe(
      'This candle came in late (after a restart or a slow feed), so its prices were old. It was not read; the next candle is.',
    )
  })
})

it('distinguishes rejected requests from market declines without reflecting provider text', () => {
  const label = (extra: string) =>
    skipLabel({ skipReason: 'AI_UNAVAILABLE', headline: 'AI_ERROR: Claude API error 400' + extra })
  expect(label('')).toContain('HTTP 400')
  expect(label(' (billing)')).toContain('Check billing')
  expect(label(' (private text)')).not.toContain('private')
})

it('separates local validation and paused requests from actual rejections', () => {
  const label = (reason: string) =>
    skipLabel({ skipReason: 'AI_UNAVAILABLE', headline: 'AI_REQUEST_BLOCKED: ' + reason })
  expect(label('Invalid AI model setting')).toContain('blocked locally')
  expect(label('Repeated request rejection')).toContain('five minutes')
})
