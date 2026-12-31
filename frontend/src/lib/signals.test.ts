import { describe, expect, it } from 'vitest'
import type { LiveAnalysis, StyleRow, TargetCheckRow } from '../api/signalsTypes'
import {
  analysisHeadline,
  bestRow,
  duration,
  signedPoints,
  styleHint,
  targetSentence,
} from './signals'

function row(over: Partial<TargetCheckRow>): TargetCheckRow {
  return {
    timeframe: '15m',
    setups: 10,
    reachedTarget: 7,
    stoppedFirst: 3,
    timedOut: 0,
    notFilled: 0,
    hitRatePct: 70,
    averageResultPoints: 70.33,
    medianStopPoints: 239.9,
    medianMinutesToTarget: 60,
    t1HitRatePct: 66.6,
    medianT1Points: 239.9,
    ...over,
  }
}

describe('signal settings in plain words', () => {
  it("describes each style with the instrument's own point target", () => {
    const btc: StyleRow = {
      symbol: 'BTCUSD',
      style: 'SCALP',
      timeframe: '5m',
      targetPoints: 200,
      scalpTargetPoints: 200,
      chosen: false,
      changedAt: null,
    }
    expect(styleHint('SCALP', btc)).toBe(
      'Quick trades, minutes to an hour. Aims for 200 points first.',
    )
    expect(styleHint('SWING', btc)).toContain('day or two')
    expect(styleHint('SCALP', { ...btc, scalpsOff: 'Scalp trades are off' })).toContain('No scalps')
  })

  it('headlines an Analyse now answer in plain words', () => {
    const base: LiveAnalysis = {
      symbol: 'BTCUSD',
      style: 'SCALP',
      timeframe: '5m',
      candleOpenTime: '2026-12-10T05:00:00Z',
      analysedAt: '2026-12-10T05:05:10Z',
      regime: 'TRENDING_UP',
      regimeReason: '',
      verdict: 'TRADE',
      reason: '',
      setupType: 'TREND_PULLBACK',
      setupReason: null,
      direction: 'LONG',
      levels: null,
      ai: null,
      aiUnavailable: null,
    }
    expect(analysisHeadline(base)).toBe('Buy now: the autopilot would take this trade.')
    expect(analysisHeadline({ ...base, verdict: 'WATCH', direction: 'SHORT' })).toBe(
      'Watch: a sell idea, held back for now.',
    )
    expect(analysisHeadline({ ...base, verdict: 'STAY_OUT', direction: null })).toContain(
      'Stay out',
    )
  })

  it('turns a target check row into a sentence', () => {
    expect(targetSentence(row({}), 200)).toBe(
      'Reached +200 before the stop in 70% of 10 setups. Typical stop 239.9 points away.',
    )
    expect(targetSentence(row({ setups: 0 }), 200)).toBe('No setups to check yet.')
  })

  it('picks the candle size that earned the most per setup, only if one earned', () => {
    const best = bestRow([
      row({ timeframe: '15m', averageResultPoints: 70 }),
      row({ timeframe: '1h', averageResultPoints: 4 }),
    ])
    expect(best?.timeframe).toBe('15m')
    expect(bestRow([row({ averageResultPoints: -6 })])).toBeNull()
  })

  it('formats times and signed points', () => {
    expect(duration(45)).toBe('45 min')
    expect(duration(150)).toBe('2 h 30 min')
    expect(duration(120)).toBe('2 h')
    expect(signedPoints(70.33)).toBe('+70.3 points')
    expect(signedPoints(-6)).toBe('-6 points')
  })
})
