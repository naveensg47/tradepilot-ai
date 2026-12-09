import { describe, expect, it } from 'vitest'
import type { SignalTimeframes, TargetCheckRow } from '../api/signalsTypes'
import { aiCostLine, bestRow, duration, signedPoints, targetSentence } from './signals'

const VIEW: SignalTimeframes = {
  choices: ['15m', '1h', '4h'],
  instruments: [],
  aiCallsNeeded: 120,
  aiDollarsPerDay: 5,
  aiSpentToday: 1.2,
  aiCostPerCall: 0.04,
  aiDailyCostEstimate: 4.8,
}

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
  it('says what a day of AI checks costs against the budget', () => {
    expect(aiCostLine(VIEW)).toEqual({
      text: 'A full day at these settings needs up to 120 AI checks, about $4.80 of your $5.00 daily AI budget. Spent today: $1.20.',
      overBudget: false,
    })
    expect(aiCostLine({ ...VIEW, aiDailyCostEstimate: 7.68 }).overBudget).toBe(true)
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
