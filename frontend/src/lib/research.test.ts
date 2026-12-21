import { describe, expect, it } from 'vitest'
import type {
  AdoptedStrategy,
  CandidateResult,
  PlaybookResult,
  SliceStats,
  StrategyHealth,
} from '../api/researchTypes'
import {
  adoptionFacts,
  orderByOlderMonths,
  byMarketLine,
  checksSummary,
  costSentence,
  healthOf,
  durationWords,
  entryRule,
  exitRule,
  groupCandidates,
  groupInUse,
  monthsBetween,
  playbookHeadline,
  playbookVersusSingle,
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

describe('regime playbooks', () => {
  const playbook = (totalR: number): PlaybookResult => ({
    id: 'pb1',
    symbol: 'BTCUSD',
    style: 'SCALP',
    timeframe: '15m',
    trending: candidate({ regime: 'TRENDING' }),
    ranging: null,
    training: STATS,
    unseen: { ...STATS, totalR },
    recent: STATS,
    profitableQuarters: 4,
    quarters: 5,
    verdict: 'HELD_UP',
    curve: [],
  })

  it('splits results by market in one line', () => {
    expect(
      byMarketLine([
        { market: 'TRENDING', trades: 40, totalR: 12.34, avgR: 0.3, winRatePct: 50 },
        { market: 'RANGING', trades: 1, totalR: -5.1, avgR: -5.1, winRatePct: 0 },
      ]),
    ).toBe('Trending: 40 trades, +12.3R · Sideways: 1 trade, -5.1R')
    expect(byMarketLine(undefined)).toBeNull()
    expect(byMarketLine([])).toBeNull()
  })

  it('heads a playbook with its unseen months', () => {
    const w = {
      symbol: 'BTCUSD',
      from: '2025-01-01T00:00:00Z',
      split: '2026-05-01T00:00:00Z',
      to: '2026-12-01T00:00:00Z',
    }
    expect(playbookHeadline(playbook(9.5), w)).toBe(
      'Switching by market on the last 7 months, which it never saw: 40 trades, won 55%, +9.5R after fees.',
    )
  })

  it('compares a playbook with the best single strategy of its style', () => {
    const singles = [
      candidate({ unseen: { ...STATS, totalR: 4 } }),
      candidate({ id: 'x', verdict: 'FAILED', unseen: { ...STATS, totalR: 50 } }),
      candidate({ id: 'y', style: 'SWING', unseen: { ...STATS, totalR: 30 } }),
    ]
    expect(playbookVersusSingle(playbook(9.5), singles)).toBe(
      '5.5R better than the best single strategy (+4.0R) on those months.',
    )
    expect(playbookVersusSingle(playbook(1), singles)).toBe(
      '3.0R behind the best single strategy (+4.0R) on those months.',
    )
    expect(playbookVersusSingle(playbook(4.2), singles)).toContain('About the same')
    expect(playbookVersusSingle(playbook(4), [])).toContain('only option')
  })

  it('shows a playbook as one item in use', () => {
    const base: AdoptedStrategy = {
      id: 1,
      symbol: 'BTCUSD',
      style: 'SCALP',
      family: 'BREAKOUT',
      timeframe: '15m',
      params: {},
      stopPoints: 200,
      targetPoints: 300,
      breakEvenAtR: 0,
      timeStopBars: 12,
      candidateId: 'c',
      adoptedAt: '2026-12-10T10:00:00Z',
      regime: null,
      withTrendOnly: false,
      playbookId: null,
    }
    const items = groupInUse([
      base,
      { ...base, id: 2, symbol: 'XAUTUSD', regime: 'TRENDING', playbookId: 'pb' },
      { ...base, id: 3, symbol: 'XAUTUSD', regime: 'RANGING', playbookId: 'pb' },
    ])
    expect(items).toHaveLength(2)
    expect(items[0].single?.id).toBe(1)
    expect(items[1].single).toBeNull()
    expect(items[1].trending?.id).toBe(2)
    expect(items[1].ranging?.id).toBe(3)
  })
})

describe('robustness checks and strategy health (ADR-0067)', () => {
  const report = {
    profitableFolds: 2,
    folds: 3,
    neighbourAvgR: 0.1,
    stressFactor: 1.5,
    stressedUnseenAvgR: 0.2,
    edgeConfidencePct: 85,
    edgeLowAvgR: 0.01,
    worstLikelyDrawdownR: 6.54,
    avgCostR: 0.153,
    checks: [
      { code: 'UNSEEN_PROFIT' as const, passed: true, detail: 'Made +0.40R a trade' },
      { code: 'ENOUGH_TRADES' as const, passed: false, detail: '9 trades (needs 15)' },
    ],
  }

  it('sums up the checks and names the missing ones', () => {
    expect(checksSummary(report)).toBe('Passed 1 of 2 checks. Missing: enough trades to judge.')
    expect(checksSummary({ ...report, checks: [report.checks[0]] })).toBe('Passed 1 of 1 checks.')
    expect(checksSummary(null)).toBeNull()
  })

  it('says what costs ate and the dip to be ready for', () => {
    expect(costSentence(report)).toContain('0.15R a trade')
    expect(costSentence(report)).toContain('-6.5R')
  })

  it('takes the worst check of a playbook in use', () => {
    const part = (id: number) => ({ id }) as AdoptedStrategy
    const item = {
      key: 'p1',
      symbol: 'XAUTUSD',
      style: 'INTRADAY' as const,
      timeframe: '15m',
      single: null,
      trending: part(1),
      ranging: part(2),
      retireId: 1,
      adoptedAt: '2026-12-15T00:00:00Z',
    }
    const check = (adoptedStrategyId: number, status: StrategyHealth['status']) =>
      ({ adoptedStrategyId, status }) as StrategyHealth
    expect(
      healthOf(item, [check(1, 'HEALTHY'), check(2, 'WEAKENING'), check(9, 'BROKEN')])?.status,
    ).toBe('WEAKENING')
    expect(healthOf(item, [])).toBeNull()
  })
})

describe('orderByOlderMonths (U07)', () => {
  const slice = (avgR: number, trades: number) =>
    ({ avgR, trades, maxDrawdownR: 2 }) as unknown as import('../api/researchTypes').SliceStats

  it('ranks by the older months only and puts failed ones last', () => {
    const items = [
      { id: 'a', verdict: 'HELD_UP' as const, training: slice(0.1, 100), unseen: slice(0.9, 100) },
      { id: 'b', verdict: 'PROMISING' as const, training: slice(0.3, 100), unseen: slice(0.1, 50) },
      { id: 'c', verdict: 'FAILED' as const, training: slice(0.9, 100), unseen: slice(-1, 50) },
    ]
    expect(orderByOlderMonths(items).map((i) => i.id)).toEqual(['b', 'a', 'c'])
  })

  it('calls out a small never-seen sample in the review facts', () => {
    const facts = adoptionFacts({ training: slice(0.2, 80), unseen: slice(0.2, 12) }, undefined)
    expect(facts[0]).toMatch(/Only 12 trades.*small sample/)
    expect(facts.at(-1)).toMatch(/not run/)
  })
})
