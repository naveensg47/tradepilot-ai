import { describe, expect, it } from 'vitest'
import type { CandidateResult, SliceStats } from '../api/researchTypes'
import {
  durationWords,
  entryRule,
  exitRule,
  groupCandidates,
  monthsBetween,
  sliceSentence,
  unseenHeadline,
} from './research'

const STATS: SliceStats = {
  trades: 40,
  wins: 22,
  winRatePct: 55,
  totalR: 9.5,
  avgR: 0.2375,
  profitFactor: 1.6,
  maxDrawdownR: 4,
  longestLosingStreak: 3,
  returnPct: 4.8,
  maxDrawdownPct: 2,
}

function candidate(over: Partial<CandidateResult> = {}): CandidateResult {
  return {
    id: 'abc',
    symbol: 'BTCUSD',
    style: 'SCALP',
    family: 'TREND_PULLBACK',
    params: { fast: 9, slow: 21 },
    timeframe: '15m',
    stopPoints: 200,
    targetPoints: 300,
    breakEvenAtR: 1,
    timeStopBars: 12,
    training: STATS,
    unseen: STATS,
    recent: STATS,
    profitableQuarters: 5,
    quarters: 7,
    verdict: 'HELD_UP',
    curve: [],
    ...over,
  }
}

describe('research phrases', () => {
  it('describes entries and exits in plain words', () => {
    expect(entryRule(candidate())).toContain('dips to the 9-candle average')
    expect(exitRule(candidate())).toBe(
      'Stop-loss 200 points, take-profit 300 points. Stop moves to the entry once the trade is ' +
        '200 points in profit. Closes after 3 hours if neither is hit.',
    )
    expect(exitRule(candidate({ breakEvenAtR: 0, timeframe: '4h', timeStopBars: 60 }))).toBe(
      'Stop-loss 200 points, take-profit 300 points. Closes after 10 days if neither is hit.',
    )
  })

  it('formats durations and months', () => {
    expect(durationWords(45)).toBe('45 minutes')
    expect(durationWords(90)).toBe('1.5 hours')
    expect(durationWords(60)).toBe('1 hour')
    expect(monthsBetween('2026-06-01T00:00:00Z', '2026-12-01T00:00:00Z')).toBe(6)
  })

  it('leads with the result on unseen months', () => {
    const w = {
      symbol: 'BTCUSD',
      from: '2025-01-01T00:00:00Z',
      split: '2026-06-01T00:00:00Z',
      to: '2026-12-01T00:00:00Z',
    }
    expect(unseenHeadline(candidate(), w)).toBe(
      'On the last 6 months, which it never saw: 40 trades, won 55%, +9.5R after fees.',
    )
    expect(sliceSentence(STATS, 0.5)).toBe(
      '40 trades, won 55%, +4.8% on the balance at 0.5% risk per trade, after fees.',
    )
  })

  it('groups by instrument then style in order', () => {
    const groups = groupCandidates([
      candidate({ id: '1' }),
      candidate({ id: '2', style: 'SWING' }),
      candidate({ id: '3', symbol: 'XAUTUSD' }),
      candidate({ id: '4' }),
    ])
    expect(groups.map((g) => g.symbol)).toEqual(['BTCUSD', 'XAUTUSD'])
    expect(groups[0].styles.map((s) => s.items.map((c) => c.id))).toEqual([['1', '4'], ['2']])
  })
})
