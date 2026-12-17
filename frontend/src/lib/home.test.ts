import { describe, expect, it } from 'vitest'
import type { ExchangeAccount } from '../api/autopilotTypes'
import type { ScoreLine } from '../api/insightsTypes'
import { balanceView, openResult, pointsByMarket } from './home'

const account = (over: Partial<ExchangeAccount>): ExchangeAccount => ({
  fetchedAt: '2026-12-17T10:00:00Z',
  testnet: true,
  asset: 'USD',
  balance: '1000',
  positions: [],
  orders: [],
  error: null,
  ...over,
})

const line = (symbol: string, calls: number, netPoints: number): ScoreLine => ({
  symbol,
  calls,
  waitingOrLive: 0,
  missed: 0,
  wins: 0,
  losses: 0,
  winRatePct: null,
  tp1Hits: 0,
  tp2Hits: 0,
  tp3Hits: 0,
  pointsWon: 0,
  pointsLost: 0,
  netPoints,
})

describe('home numbers', () => {
  it('sums only priced trades and counts the rest', () => {
    expect(openResult([10, null, -4])).toEqual({ usd: 6, unpriced: 1 })
    expect(openResult([null, undefined])).toEqual({ usd: null, unpriced: 2 })
    expect(openResult([])).toEqual({ usd: null, unpriced: 0 })
  })

  it('never shows a missing balance as zero', () => {
    expect(balanceView(account({ balance: null, error: 'Delta is down' }), false)).toEqual({
      value: null,
      hint: 'Unknown: Delta is down',
    })
    expect(balanceView(undefined, true).value).toBeNull()
    expect(balanceView(account({ balance: '0' }), false).value).toBe(0)
    expect(balanceView(account({ testnet: false }), false).hint).toBe('Delta')
  })

  it('keeps gold and Bitcoin points apart', () => {
    const text = pointsByMarket([
      line('ALL', 5, 312.5),
      line('XAUTUSD', 3, 12.5),
      line('BTCUSD', 2, 300),
    ])
    expect(text).toMatch(/Gold .*12\.5/)
    expect(text).toMatch(/Bitcoin .*300/)
    expect(text).not.toMatch(/312/)
  })
})
