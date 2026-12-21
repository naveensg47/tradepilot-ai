import { describe, expect, it } from 'vitest'
import type { Trade } from '../api/autopilotTypes'
import { resultsByType, tradesOfType, tradeTypeOf } from './tradeTypes'

/** A closed trade with a type and a result after fees. */
function closed(id: number, tradeType: Trade['tradeType'], pnl: string): Trade {
  return {
    id,
    decisionId: id,
    symbol: 'XAUTUSD',
    direction: 'LONG',
    status: 'CLOSED',
    contracts: 1,
    filledContracts: 1,
    plannedEntry: '4000',
    stopPrice: '3990',
    takeProfitPrice: '4030',
    entryPrice: '4000',
    exitPrice: '4010',
    fees: '0.5',
    pnl,
    riskPct: '3',
    riskAmount: '5',
    exitReason: 'TAKE_PROFIT',
    note: null,
    createdAt: '2026-12-21T10:00:00Z',
    entryExpiresAt: '2026-12-21T10:15:00Z',
    openedAt: '2026-12-21T10:01:00Z',
    closedAt: '2026-12-21T12:00:00Z',
    plan: null,
    tradeType,
  }
}

describe('trade types', () => {
  const trades = [
    closed(1, 'SCALP', '-2'),
    closed(2, 'SCALP', '1'),
    closed(3, 'SWING', '12.5'),
    closed(4, null, '3'),
  ]

  it('filters a tab and keeps every trade on All', () => {
    expect(tradesOfType(trades, 'SCALP').map((t) => t.id)).toEqual([1, 2])
    expect(tradesOfType(trades, 'INTRADAY')).toEqual([])
    expect(tradesOfType(trades, 'ALL')).toHaveLength(4)
    expect(tradeTypeOf(trades[3])).toBeNull()
  })

  it('adds up each type, listing types with no trades too', () => {
    const results = resultsByType(trades)

    expect(results.map((r) => r.type)).toEqual(['SCALP', 'INTRADAY', 'SWING'])
    expect(results[0]).toMatchObject({ total: 2, summary: { wins: 1, losses: 1, net: -1 } })
    expect(results[1]).toMatchObject({ total: 0, summary: { count: 0 } })
    expect(results[2].summary.net).toBe(12.5)
  })
})
