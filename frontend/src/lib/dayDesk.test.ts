import { describe, expect, it } from 'vitest'
import type { PastDayChain, PastDayTrade } from '../api/pastDayTypes'
import type { Bar } from './candles'
import { chainAt, deskTotals, optionDay, positionsAt } from './dayDesk'

const OPENS = Date.parse('2026-12-30T03:45:00Z') / 1000
const iso = (minute: number) => new Date((OPENS + minute * 60) * 1000).toISOString()
const at = (minute: number) => OPENS + minute * 60
const CLOSES = at(375)

/** A bitcoin trade that risks 100 over 10 points. */
function plain(from: number, to: number | null, money: number): PastDayTrade {
  return {
    type: 'SCALP',
    strategy: 'Push with the day',
    side: 'SELL',
    reason: 'A push.',
    openedAt: iso(from),
    entry: 100,
    stop: 110,
    target: 80,
    closedAt: to == null ? null : iso(to),
    exit: 90,
    ended: to == null ? 'OPEN' : money > 0 ? 'TARGET' : 'STOP',
    money,
    risk: 100,
  }
}

/** A sold call, one unit, with a price each minute. */
const sold: PastDayTrade = {
  ...plain(10, 13, 30),
  options: {
    units: 1,
    minutes: [10, 11, 12, 13],
    money: [-5, -25, 15, 30],
    legs: [
      {
        side: 'SELL',
        kind: 'CE',
        strike: 100,
        expiry: '2027-01-05',
        entry: 50,
        last: 15,
        prices: [50, 70, 30, 15],
      },
    ],
  },
}

const bars: Bar[] = [100, 104, 95].map((close, i) => ({
  time: at(i * 5),
  open: close,
  high: close,
  low: close,
  close,
  volume: 0,
}))

const positions = (trades: PastDayTrade[], clock: number) =>
  positionsAt(trades, bars, clock, OPENS, CLOSES)

describe('trades at a moment of a past day', () => {
  it('prices an option with what was known, and its end only once it came', () => {
    const [running] = positions([sold], at(11.5))
    expect(running).toMatchObject({ open: true, money: -25 })
    expect(running!.legs[0]).toMatchObject({ now: 70, high: 70, low: 50, helps: false })
    expect(running!.legs[0]!.changePct).toBeCloseTo(40)

    const [ended] = positions([sold], at(13))
    expect(ended).toMatchObject({ open: false, money: 30 })
    expect(ended!.legs[0]).toMatchObject({ now: 15, high: 70, low: 15, helps: true })
  })

  it('follows a trade without options by candles that closed after it started', () => {
    expect(positions([plain(7, 300, 60)], at(9))[0]!.money).toBeCloseTo(0)
    expect(positions([plain(7, 300, 60)], at(10))[0]!.money).toBeCloseTo(-40)
    expect(positions([plain(7, 300, 60)], at(15))[0]!.money).toBeCloseTo(50)
  })

  it('adds booked and running money up', () => {
    const trades = [sold, plain(14, 300, -100), plain(20, null, 7)]
    expect(deskTotals(positions(trades, at(15)))).toEqual({
      total: 80,
      booked: 30,
      running: 50,
      open: 1,
      closed: 1,
      won: 1,
    })
    expect(deskTotals(positions(trades, CLOSES))).toMatchObject({
      total: -63,
      booked: -70,
      running: 7,
      open: 1,
      closed: 2,
    })
  })
})

describe('the option chain at a moment', () => {
  const chain: PastDayChain = {
    expiry: '2027-01-05',
    strikes: [50, 100, 150],
    before: { at: iso(-900), spot: 100, calls: [40, 20, 0], puts: [1, 20, 40] },
    steps: [
      { at: iso(5), spot: 100, calls: [50, 30, 5], puts: [1, 10, 45] },
      { at: iso(10), spot: 140, calls: [90, 42, 11], puts: [0, 2, 12] },
    ],
  }

  it('shows nothing of later prices', () => {
    expect(chainAt(chain, at(4))).toBeNull()
    const early = chainAt(chain, at(9))!
    expect(early.spot).toBe(100)
    expect(early.rows.map((r) => r.near)).toEqual([false, true, false])
    expect(early.rows[1]!.call).toEqual({ price: 30, changePct: 50 })
    expect(early.rows[2]!.call.changePct).toBeNull()
    expect(chainAt(chain, at(10))!.rows.find((r) => r.near)!.strike).toBe(150)
    expect(optionDay(chain, { strike: 100, kind: 'CE' }, at(9))).toEqual([30])
    expect(optionDay(chain, { strike: 100, kind: 'CE' }, at(10))).toEqual([30, 42])
  })
})
