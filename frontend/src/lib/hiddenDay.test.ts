import { describe, expect, it } from 'vitest'
import type { PastDayGame, PastDayOrder, PastDayTrade } from '../api/pastDayTypes'
import { closedByHand, gameTally, neutralShift, orderAt, usualPoints } from './hiddenDay'

const OPENS = Date.parse('2026-12-30T03:45:00Z') / 1000
const iso = (minute: number) => new Date((OPENS + minute * 60) * 1000).toISOString()

describe('a hidden day', () => {
  it('is drawn on a neutral date at the same time of day', () => {
    const shown = new Date((OPENS + neutralShift(OPENS)) * 1000).toISOString()
    expect(shown).toMatch(/^200[01]-.*T03:45:00/)
  })

  it('offers distances that fit the market and turns them into prices', () => {
    const bars = [{ time: 0, open: 100, high: 110, low: 100, close: 105, volume: 0 }]
    expect(usualPoints(bars, 'SCALP')).toEqual({ stop: 20, target: 40 })
    expect(usualPoints([], 'SCALP')).toBeNull()

    const sell = orderAt(OPENS + 125, 105, 'SCALP', 'SELL', { stop: 20, target: 40 })
    expect(sell).toMatchObject({ at: iso(2), stop: 125, target: 65, closeAt: null })
  })

  it('closes only the order the running trade came from', () => {
    const order = (minute: number, closeAt: string | null = null): PastDayOrder => ({
      at: iso(minute),
      type: 'SCALP',
      side: 'BUY',
      stop: 1,
      target: 3,
      closeAt,
    })
    const trade = { type: 'SCALP', side: 'BUY', openedAt: iso(41) } as PastDayTrade
    const after = closedByHand([order(10, iso(20)), order(40)], trade, OPENS + 50 * 60)
    expect(after.map((o) => o.closeAt)).toEqual([iso(20), iso(50)])
  })

  it('counts the AI only on days it traded', () => {
    const score = (money: number) => ({ money, trades: 1, won: 1 })
    const game = (own: number, rules: number, ai: number | null): PastDayGame => ({
      market: 'BTCUSD',
      day: '2026-12-30',
      currency: 'USD',
      own: score(own),
      rules: score(rules),
      ai: ai == null ? null : score(ai),
    })
    expect(gameTally([game(5, 1, null), game(5, 9, 2), game(0, 0, 3)])).toEqual({
      days: 3,
      beatRules: 1,
      aiDays: 2,
      beatAi: 1,
    })
  })
})
