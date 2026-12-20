import { expect, it } from 'vitest'
import type { LivePrices } from '../hooks/useLivePrices'
import { positionQuote } from './positionQuote'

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
