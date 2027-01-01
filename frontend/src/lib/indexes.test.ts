import { describe, expect, it } from 'vitest'
import type { IndexState } from '../api/indexesTypes'
import { indexState, indexTrade } from '../test/indexes'
import {
  dayRead,
  indexLevels,
  indiaDay,
  legName,
  minutesLate,
  nearestStrike,
  oneBet,
  openNow,
  optionCost,
  rupees,
  signedPct,
  signedRupees,
  tally,
  tradeMarkers,
  tradingDay,
  usualDayMove,
} from './indexes'

describe('amounts and days', () => {
  it('writes rupees in Indian groups', () => {
    expect(rupees(1642907.5)).toBe('₹16,42,908')
    expect(signedRupees(-17516)).toBe('−₹17,516')
    expect(signedRupees(0)).toBe('₹0')
    expect(signedRupees(null)).toBe('–')
    expect(signedPct(-0.136)).toBe('−0.14%')
  })

  it('names the Indian trading day in every time zone', () => {
    expect(tradingDay('2027-01-04')).toBe('4 Jan 2027')
    expect(indiaDay(Date.parse('2027-01-03T19:00:00Z'))).toBe('2027-01-04')
  })
})

describe('minutesLate', () => {
  const now = Date.parse('2027-01-04T05:00:00Z')

  it('calls an old price late only while the exchange trades', () => {
    const old = indexState({ at: '2027-01-04T04:45:00Z' })
    expect(minutesLate(old, now)).toBe(15)
    expect(minutesLate({ ...old, open: false }, now)).toBeNull()
    expect(minutesLate({ ...old, at: '2027-01-04T04:58:30Z' }, now)).toBeNull()
  })
})

describe('dayRead', () => {
  it.each<[string, Partial<IndexState>, string]>([
    ['above everything', { last: 25500 }, 'Above the previous day’s high'],
    ['below everything', { last: 25000 }, 'Below the previous day’s low'],
    ['above the opening range', { last: 25350 }, 'Above the first 15 minutes'],
    ['below the opening range', { last: 25220 }, 'Below the first 15 minutes'],
    ['inside it', { last: 25275 }, 'In the middle'],
    ['no price', { last: null }, 'Not enough prices yet'],
  ])('%s', (_, changes, title) => {
    expect(dayRead(indexState(changes)).title).toBe(title)
  })
})

describe('indexLevels', () => {
  it('draws two marks at one price once and leaves out unknown ones', () => {
    const levels = indexLevels(indexState({ dayHigh: 25400, average50: null }))
    expect(levels.filter((l) => l.price === 25400).map((l) => l.title)).toEqual([
      'Previous day high',
    ])
    expect(levels.map((l) => l.title)).not.toContain('50-day average')
  })
})

describe('tradeMarkers', () => {
  const bars = [0, 300, 600].map((time) => ({
    time,
    open: 1,
    high: 1,
    low: 1,
    close: 1,
    volume: 0,
  }))

  it('marks the candle a trade started and ended in', () => {
    const trade = indexTrade({
      state: 'CLOSED',
      side: 'SELL',
      openedAt: '1970-01-01T00:06:00Z',
      closedAt: '1970-01-01T00:11:00Z',
      netRupees: -400,
    })
    expect(tradeMarkers([trade], bars)).toEqual([
      { time: 300, kind: 'short', text: 'Scalp' },
      { time: 600, kind: 'note', text: '−₹400' },
    ])
  })

  it('leaves out what happened before the first candle', () => {
    expect(tradeMarkers([indexTrade({ openedAt: '1969-12-31T00:00:00Z' })], bars)).toEqual([])
  })
})

describe('trades', () => {
  it('adds up only ended trades', () => {
    const ended = { state: 'CLOSED', chargesRupees: 60 } as const
    expect(
      tally([
        indexTrade({ netRupees: 999 }),
        indexTrade({ ...ended, netRupees: 500 }),
        indexTrade({ ...ended, netRupees: -200 }),
      ]),
    ).toEqual({ trades: 2, won: 1, netRupees: 300, chargesRupees: 120 })
  })

  it('calls the same way in both indexes one bet', () => {
    const nifty = indexTrade()
    const sensex = indexTrade({ market: 'SENSEX' })
    expect(oneBet([nifty, sensex])).toBe(true)
    expect(oneBet([nifty, { ...sensex, side: 'SELL' }])).toBe(false)
    expect(oneBet([nifty, nifty])).toBe(false)
    expect(oneBet([nifty, { ...sensex, state: 'CLOSED' }])).toBe(false)
  })

  it('counts running trades without a price instead of taking them as zero', () => {
    const future = indexTrade({ netRupees: null })
    expect(openNow([indexTrade({ netRupees: 300 }), future])).toEqual({ rupees: 300, unpriced: 1 })
    expect(openNow([future])).toEqual({ rupees: null, unpriced: 1 })
  })

  it('names a leg in plain words', () => {
    const [leg] = indexTrade().legs
    expect(legName(leg)).toBe('Buy 25,300 call')
    expect(legName({ ...leg, side: 'SELL', kind: 'FUT', strike: null })).toBe('Sell futures')
  })
})

describe('options', () => {
  it('works out the cost, the break-even and the points needed', () => {
    expect(optionCost(25300, 100, 'CE', 25275, 65)).toEqual({
      lot: 6500,
      breakEven: 25400,
      pointsNeeded: 125,
    })
    expect(optionCost(25300, 100, 'PE', 25275, 65)).toMatchObject({
      breakEven: 25200,
      pointsNeeded: 75,
    })
    expect(optionCost(25300, null, 'CE', 25275, 65)).toBeNull()
  })

  it('finds the strike nearest to the price', () => {
    const strikes = [{ strike: 25250 }, { strike: 25300 }]
    expect(nearestStrike(strikes, 25276)).toBe(strikes[1])
    expect(nearestStrike(strikes, null)).toBeUndefined()
  })

  it('turns the yearly VIX into a day', () => {
    expect(usualDayMove(25200, 15.875)).toBeCloseTo(252, 0)
    expect(usualDayMove(25200, null)).toBeNull()
  })
})
