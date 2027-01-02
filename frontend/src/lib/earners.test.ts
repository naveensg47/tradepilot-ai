import { describe, expect, it } from 'vitest'
import type { CalendarEvent } from '../api/autopilotTypes'
import type { StrategyRecord } from '../api/researchTypes'
import { nextStart, nextTradedNews, ruleRecord, topEarners, TREND_RULE } from './earners'

const record = (over: Partial<StrategyRecord>): StrategyRecord => ({
  name: 'Range reversal',
  source: 'AI',
  symbol: 'BTCUSD',
  style: 'SCALP',
  trades: 2,
  wins: 1,
  pnl: 1,
  ...over,
})

describe('what earns (ADR-0208)', () => {
  it('adds a strategy up over its trade types and leaves out losers and the two rules', () => {
    const records = [
      record({}),
      record({ style: 'INTRADAY', pnl: 2 }),
      record({ name: 'Pullback', pnl: 2.5 }),
      record({ name: 'Breakout', pnl: -4 }),
      record({ name: TREND_RULE, source: 'FIXED_RULE', symbol: 'XAUTUSD', pnl: 9 }),
    ]
    expect(topEarners(records, 3)).toEqual([
      expect.objectContaining({ name: 'Range reversal', trades: 4, wins: 2, pnl: 3 }),
      expect.objectContaining({ name: 'Pullback' }),
    ])
    expect(ruleRecord(records, TREND_RULE)).toEqual({ trades: 2, wins: 1, pnl: 9 })
  })

  it('picks the nearer start price', () => {
    const market = { symbol: 'BTCUSD', buyAbove: 110, sellBelow: 95, note: null }
    expect(nextStart(market, 100)).toEqual({ buy: false, price: 95, awayPct: 5 })
    expect(nextStart(market, 108)?.buy).toBe(true)
    expect(nextStart(market, 120)?.awayPct).toBe(0)
    expect(nextStart(market, null)).toBeNull()
    expect(nextStart({ ...market, buyAbove: null }, 100)).toBeNull()
  })

  it('finds the next traded news, not a press conference or other news', () => {
    const event = (id: number, title: string, kind: string | null, eventTime: string) =>
      ({ id, title, kind, eventTime, impact: 'HIGH', source: 'FEED' }) as CalendarEvent
    const events = [
      event(1, 'CPI m/m', 'CPI', '2027-01-13T13:30:00Z'),
      event(2, 'FOMC Press Conference', 'FOMC', '2027-01-06T19:30:00Z'),
      event(3, 'JOLTS Job Openings', 'JOLTS', '2027-01-05T15:00:00Z'),
      event(4, 'Non-Farm Employment Change', 'JOBS', '2027-01-08T13:30:00Z'),
      event(5, 'CPI m/m', 'CPI', '2027-01-01T13:30:00Z'),
    ]
    expect(nextTradedNews(events, Date.parse('2027-01-02T00:00:00Z'))).toEqual({
      at: '2027-01-08T13:30:00Z',
      label: 'US jobs report',
    })
  })
})
