import { describe, expect, it } from 'vitest'
import type { DecisionSummary } from '../api/insightsTypes'
import { decisionLevels, decisionMarkers, decisionTitle, signalOutcome } from './decisions'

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
    expect(decisionTitle(signal)).toBe('Long · Taken')
    expect(decisionTitle(skipped)).toBe('Stayed out: chaotic market')
    expect(decisionTitle({ ...skipped, skipReason: 'SOMETHING_NEW' })).toBe('SOMETHING_NEW')
  })

  it('marks signals, and skipped candles only when asked, on the chart timeframe', () => {
    const tenOClock = Date.parse('2026-12-07T10:00:00Z') / 1000
    expect(decisionMarkers([signal, skipped], '1h', false)).toEqual([
      { time: tenOClock, kind: 'long', text: '#7 Long' },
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
})
