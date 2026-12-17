import { describe, expect, it } from 'vitest'
import type { ExchangeAccount, ExchangePosition, KillSummary } from '../api/autopilotTypes'
import {
  afterPanic,
  exposureOf,
  formatPoints,
  networkLabel,
  panicQuestion,
  pointsInFavour,
} from './panic'

const long: ExchangePosition = {
  symbol: 'XAUTUSD',
  side: 'LONG',
  contracts: 3,
  entryPrice: '2650.5',
}

describe('pointsInFavour', () => {
  it('counts a rise as a gain for a long and a loss for a short', () => {
    expect(pointsInFavour(long, '2655')).toBe(4.5)
    expect(pointsInFavour({ ...long, side: 'SHORT' }, '2655')).toBe(-4.5)
  })

  it('is unknown without an entry or a price', () => {
    expect(pointsInFavour({ ...long, entryPrice: null }, '2655')).toBeNull()
    expect(pointsInFavour(long, null)).toBeNull()
  })
})

describe('formatPoints', () => {
  it('signs and rounds', () => {
    expect(formatPoints(4.5)).toBe('+4.5 pts')
    expect(formatPoints(-1200.456)).toBe('−1,200.46 pts')
    expect(formatPoints(0)).toBe('0 pts')
    expect(formatPoints(null)).toBe('–')
  })
})

describe('panicQuestion', () => {
  it('names only what is there', () => {
    expect(panicQuestion(2, 3)).toBe('Close 2 trades, cancel 3 orders and stop the autopilot?')
    expect(panicQuestion(1, 0)).toBe('Close 1 trade and stop the autopilot?')
    expect(panicQuestion(0, 0)).toBe('Stop the autopilot?')
  })
})

describe('panic exposure and confirmation (U13)', () => {
  const account = (over: Partial<ExchangeAccount> = {}): ExchangeAccount =>
    ({
      fetchedAt: '2026-12-14T10:00:10Z',
      testnet: true,
      asset: 'USD',
      balance: '1000',
      positions: [],
      orders: [],
      error: null,
      ...over,
    }) as ExchangeAccount
  const summary: KillSummary = {
    killedAt: '2026-12-14T10:00:05Z',
    closedPositions: [],
    cancelledOrders: [],
    failures: [],
    resumeInfo: '',
  }

  it('never reports zero when Delta could not be read', () => {
    expect(exposureOf(undefined, true)).toEqual({ known: false, reason: 'Could not read Delta.' })
    expect(exposureOf(undefined, false).known).toBe(false)
    expect(exposureOf(account({ error: 'Delta is down' }), false)).toEqual({
      known: false,
      reason: 'Delta is down',
    })
    expect(exposureOf(account(), false)).toEqual({ known: true, positions: 0, orders: 0 })
  })

  it('names the network only once Delta is read', () => {
    expect(networkLabel(undefined)).toBe('Delta: unknown')
    expect(networkLabel(account({ error: 'x' }))).toBe('Delta: unknown')
    expect(networkLabel(account())).toBe('TESTNET')
    expect(networkLabel(account({ testnet: false }))).toBe('REAL MONEY')
  })

  it('confirms flat only from a clean read after the press', () => {
    expect(afterPanic(summary, account(), false).state).toBe('FLAT')
    expect(afterPanic(summary, account({ fetchedAt: '2026-12-14T10:00:00Z' }), false).state).toBe(
      'CHECKING',
    )
    expect(afterPanic(summary, undefined, false).state).toBe('CHECKING')
    expect(afterPanic(summary, account(), true).state).toBe('UNKNOWN')
    expect(afterPanic(summary, account({ error: 'down' }), false).state).toBe('UNKNOWN')
    const open = afterPanic(
      summary,
      account({ positions: [{ symbol: 'XAUTUSD', side: 'LONG', contracts: 1, entryPrice: '1' }] }),
      false,
    )
    expect(open).toEqual({
      state: 'STILL_OPEN',
      text: 'Not out yet: Delta still shows 1 trade open. Close them in the Delta app.',
    })
  })
})
