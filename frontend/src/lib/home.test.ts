import { describe, expect, it } from 'vitest'
import type { ExchangeAccount } from '../api/autopilotTypes'
import { balanceView, openResult } from './home'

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
})
