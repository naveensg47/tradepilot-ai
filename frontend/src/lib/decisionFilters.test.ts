import { describe, expect, it } from 'vitest'
import type { DecisionSummary } from '../api/insightsTypes'
import type { Trade } from '../api/autopilotTypes'
import {
  accountVerdict,
  distinct,
  filterDecisions,
  NO_FILTERS,
  noTradeKind,
} from './decisionFilters'

/** A read with only the fields the filters look at. */
function read(over: Partial<DecisionSummary>): DecisionSummary {
  return {
    id: 1,
    symbol: 'XAUTUSD',
    timeframe: '15m',
    candleOpenTime: '2026-12-21T10:00:00Z',
    decidedAt: '2026-12-21T10:15:02Z',
    outcome: 'SKIPPED',
    regime: null,
    skipReason: null,
    headline: null,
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
    ...over,
  }
}

describe('noTradeKind', () => {
  it('keeps a technical failure apart from the AI saying no and from a rule', () => {
    expect(noTradeKind('AI_UNAVAILABLE')).toBe('TECHNICAL')
    expect(noTradeKind('LATE_CLOSE')).toBe('TECHNICAL')
    expect(noTradeKind('NO_SETUP')).toBe('AI_SAID_NO')
    expect(noTradeKind('LOW_REWARD_TO_RISK')).toBe('RULE')
    expect(noTradeKind(null)).toBeNull()
  })
})

describe('filterDecisions', () => {
  const list = [
    read({ id: 1, outcome: 'SIGNAL', direction: 'LONG' }),
    read({ id: 2, direction: 'SHORT', skipReason: 'LOW_CONVICTION', timeframe: '5m' }),
    read({ id: 3, skipReason: 'AI_UNAVAILABLE' }),
  ]

  it('applies side, size, kind and reason together', () => {
    expect(filterDecisions(list, NO_FILTERS)).toHaveLength(3)
    expect(filterDecisions(list, { ...NO_FILTERS, side: 'LONG' }).map((d) => d.id)).toEqual([1])
    expect(filterDecisions(list, { ...NO_FILTERS, timeframe: '5m' }).map((d) => d.id)).toEqual([2])
    expect(filterDecisions(list, { ...NO_FILTERS, kind: 'TECHNICAL' }).map((d) => d.id)).toEqual([
      3,
    ])
    expect(
      filterDecisions(list, { ...NO_FILTERS, reason: 'LOW_CONVICTION' }).map((d) => d.id),
    ).toEqual([2])
  })

  it('lists only values that are loaded', () => {
    expect(distinct(list, (d) => d.timeframe)).toEqual(['15m', '5m'])
    expect(distinct(list, (d) => d.skipReason)).toEqual(['AI_UNAVAILABLE', 'LOW_CONVICTION'])
  })
})

describe('accountVerdict', () => {
  const trade = { id: 9, decisionId: 2 } as Trade

  it('finds the trade, and says "not known" rather than "not traded" when unsure', () => {
    expect(accountVerdict(2, [trade], false)).toEqual({ kind: 'TRADED', trade })
    expect(accountVerdict(3, [trade], true)).toEqual({ kind: 'NOT_TRADED' })
    expect(accountVerdict(3, [trade], false)).toEqual({ kind: 'UNKNOWN' })
    expect(accountVerdict(3, undefined, true)).toEqual({ kind: 'UNKNOWN' })
  })
})
