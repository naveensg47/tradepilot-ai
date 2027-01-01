import { describe, expect, it } from 'vitest'
import type { PastDayTrade } from '../api/pastDayTypes'
import { dayDamage, signedPct } from './hardDays'

const CLOSES = Date.parse('2026-12-04T18:30:00Z') / 1000

/** A trade that risks 100 and ends with the given money. */
function trade(opened: string, closed: string | null, money: number): PastDayTrade {
  return {
    type: 'INTRADAY',
    strategy: 's',
    side: 'BUY',
    reason: '',
    openedAt: `2026-12-04T${opened}:00Z`,
    entry: 1,
    stop: null,
    target: null,
    closedAt: closed && `2026-12-04T${closed}:00Z`,
    exit: 1,
    ended: closed ? 'STOP' : 'OPEN',
    money,
    risk: 100,
  }
}

describe('dayDamage', () => {
  it('opens nothing new once the daily limit is lost, but open trades run on', () => {
    const day = [
      trade('01:00', '02:00', -110),
      trade('01:30', '09:00', -50),
      trade('03:00', '04:00', -100),
      trade('05:00', '06:00', 400),
    ]
    const hit = dayDamage(day, { riskPct: 2, dailyLossPct: 4 }, CLOSES)
    expect(hit.trades).toBe(3)
    expect(hit.accountPct).toBeCloseTo(-5.2)
    expect(hit.stoppedAt).toBe(Date.parse('2026-12-04T04:00:00Z') / 1000)
  })

  it('counts everything when the limit is not reached', () => {
    const calm = dayDamage(
      [trade('01:00', '02:00', -110), trade('03:00', null, 30)],
      { riskPct: 1, dailyLossPct: 3 },
      CLOSES,
    )
    expect(calm).toMatchObject({ money: -80, trades: 2, stoppedAt: null })
  })

  it('has no share of the account for trades of a fixed size', () => {
    expect(dayDamage([trade('01:00', '02:00', -900)], null, CLOSES)).toEqual({
      money: -900,
      accountPct: null,
      trades: 1,
      stoppedAt: null,
    })
  })
})

it('writes changes with their sign', () => {
  expect([signedPct(-12.98), signedPct(3.81), signedPct(-0.01)]).toEqual([
    '−13.0%',
    '+3.8%',
    '0.0%',
  ])
})
