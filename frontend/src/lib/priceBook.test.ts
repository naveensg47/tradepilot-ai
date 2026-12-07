import { describe, expect, it } from 'vitest'
import type { Ticker } from '../api/types'
import { applyTicker, applyTickers, type PriceBook } from './priceBook'

/** Builds a ticker at a given second. */
function tick(lastPrice: string, second: number, symbol = 'BTCUSD'): Ticker {
  return {
    symbol,
    lastPrice,
    markPrice: lastPrice,
    bestBid: null,
    bestAsk: null,
    volume24h: '1',
    timestamp: new Date(second * 1000).toISOString(),
    stale: false,
  }
}

describe('applyTicker', () => {
  it('tracks direction and counts only real changes', () => {
    let book: PriceBook = {}
    book = applyTicker(book, tick('100', 1))
    expect(book.BTCUSD.direction).toBe('flat')
    book = applyTicker(book, tick('101', 2))
    expect(book.BTCUSD).toMatchObject({ direction: 'up', changeCount: 1 })
    book = applyTicker(book, tick('101', 3))
    expect(book.BTCUSD).toMatchObject({ direction: 'up', changeCount: 1 })
    book = applyTicker(book, tick('99.5', 4))
    expect(book.BTCUSD).toMatchObject({ direction: 'down', changeCount: 2 })
  })

  it('never mutates the previous book', () => {
    const before = applyTicker({}, tick('100', 1))
    const after = applyTicker(before, tick('101', 2))
    expect(before.BTCUSD.ticker.lastPrice).toBe('100')
    expect(after).not.toBe(before)
  })

  it('applies a snapshot in order', () => {
    const book = applyTickers({}, [tick('100', 1), tick('99', 2, 'XAUTUSD'), tick('101', 3)])
    expect(book.BTCUSD).toMatchObject({ direction: 'up', changeCount: 1 })
    expect(book.XAUTUSD.ticker.lastPrice).toBe('99')
  })

  it('records the delay of live updates and keeps it across REST snapshots', () => {
    let book = applyTicker({}, tick('100', 1), 1250)
    expect(book.BTCUSD.delayMs).toBe(250)
    book = applyTicker(book, tick('101', 2))
    expect(book.BTCUSD.delayMs).toBe(250)
  })

  it('clamps a negative delay from clock skew and leaves undated ticks unknown', () => {
    expect(applyTicker({}, tick('100', 2), 1000).BTCUSD.delayMs).toBe(0)
    expect(applyTicker({}, { ...tick('100', 1), timestamp: null }, 5000).BTCUSD.delayMs).toBeNull()
    expect(applyTicker({}, tick('100', 1)).BTCUSD.delayMs).toBeNull()
  })
})
