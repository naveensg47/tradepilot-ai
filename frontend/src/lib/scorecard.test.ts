import { describe, expect, it } from 'vitest'
import type { Prediction, ScoreLine } from '../api/insightsTypes'
import { callLine, lineHeadline, outcomeLine, signedPoints } from './scorecard'

const call: Prediction = {
  decisionId: 1,
  symbol: 'XAUTUSD',
  madeAt: '2026-12-11T10:00:00Z',
  direction: 'SHORT',
  setupType: 'BREAKOUT',
  conviction: 3,
  entry: 3700,
  stop: 3706,
  target1: 3690,
  target2: 3685,
  target3: 3680,
  targetPoints: 10,
  riskPoints: 6,
  result: 'WIN',
  bestTarget: 2,
  points: 12.44,
  bestMovePoints: 16,
  closedAt: '2026-12-11T11:00:00Z',
}

describe('scorecard words', () => {
  it('writes the call with its three targets', () => {
    expect(callLine(call)).toBe('Sell Gold at 3,700 · stop 3,706 · TP 3,690 / 3,685 / 3,680')
  })

  it('says how each call ended', () => {
    expect(outcomeLine(call)).toBe('Won: reached TP2, kept +12.4 pts')
    expect(
      outcomeLine({ ...call, result: 'LOSS', bestTarget: 0, points: -6, bestMovePoints: 4 }),
    ).toBe('Lost −6 pts (was +4 pts at best)')
    expect(outcomeLine({ ...call, result: 'MISSED', bestTarget: 0, points: null })).toBe(
      'The price never came to the entry',
    )
    expect(outcomeLine({ ...call, result: 'WAITING', bestTarget: 0, points: null })).toBe(
      'Waiting for the price to reach 3,700',
    )
  })

  it('signs points', () => {
    expect(signedPoints(null)).toBe('–')
    expect(signedPoints(0.01)).toBe('0 pts')
    expect(signedPoints(-1234.5)).toBe('−1,234.5 pts')
  })

  it('sums a line up', () => {
    const line: ScoreLine = {
      symbol: 'XAUTUSD',
      calls: 12,
      waitingOrLive: 1,
      missed: 1,
      wins: 7,
      losses: 3,
      winRatePct: 70,
      tp1Hits: 8,
      tp2Hits: 4,
      tp3Hits: 1,
      pointsWon: 60,
      pointsLost: -18,
      netPoints: 42,
    }
    expect(lineHeadline(line)).toBe('Gold: 12 calls, 7 right, 3 wrong (70% right), +42 pts')
    expect(lineHeadline({ ...line, symbol: 'ALL', calls: 0 })).toBe('All markets: no calls yet')
  })
})
