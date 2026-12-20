import { expect, it } from 'vitest'
import type { LivePrices } from '../hooks/useLivePrices'
import { positionQuote, positionDistances } from './positionQuote'

const now = 100000
const iso = (time: number) => new Date(time).toISOString()
function price(
  time: number,
  changes = {},
  connection: LivePrices['connection'] = 'open',
  opened = 84000,
) {
  const live: LivePrices = {
    loadError: null,
    connection,
    status: { state: 'CONNECTED', since: iso(time), lastTickAt: iso(time), symbols: ['BTCUSD'] },
    book: {
      BTCUSD: {
        delayMs: 2,
        direction: 'flat',
        changeCount: 1,
        ticker: {
          symbol: 'BTCUSD',
          timestamp: iso(time),
          lastPrice: '101',
          stale: false,
          markPrice: null,
          bestBid: null,
          bestAsk: null,
          volume24h: null,
          ...changes,
        },
      },
    },
  }
  return positionQuote(live, 'BTCUSD', now, iso(opened))
}
it('requires recent quotes from the correct live stream', () => {
  expect(price(85000)).toBe(101)
  expect(price(84999)).toBeNull()
  expect(price(101001)).toBeNull()
  expect(price(now, {}, 'open', now + 1)).toBeNull()
  expect(price(now, { symbol: 'XAUTUSD' })).toBeNull()
  expect(price(now, { stale: true })).toBeNull()
})
it('rejects missing, invalid and nonpositive last prices', () => {
  for (const lastPrice of [null, '', '-1', 'Infinity', 'bad'])
    expect(price(now, { lastPrice })).toBeNull()
})

it('measures both sides from the current stop including a locked profit', () => {
  expect(positionDistances('LONG', 101, 111, 103)).toEqual({ toStop: 2, toTarget: 8, percent: 20 })
  expect(positionDistances('SHORT', 111, 101, 109)).toEqual({ toStop: 2, toTarget: 8, percent: 20 })
})
it('clamps crossings and rejects invalid intervals and missing prices', () => {
  expect(positionDistances('SHORT', 111, 101, 112)).toEqual({
    toStop: -1,
    toTarget: 11,
    percent: 0,
  })
  expect(positionDistances('LONG', 101, 111, 111)?.percent).toBe(100)
  expect(positionDistances('LONG', 101, 100, 105)).toBeNull()
  expect(positionDistances('SHORT', 101, 101, 101)).toBeNull()
  expect(positionDistances('LONG', 100, 110, null)).toBeNull()
  expect(positionDistances('LONG', NaN, 110, 105)).toBeNull()
})
