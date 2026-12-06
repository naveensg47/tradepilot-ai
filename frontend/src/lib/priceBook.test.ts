import { describe, expect, it } from 'vitest'
import type { Ticker } from '../api/types'
import { applyTicker, applyTickers, MAX_HISTORY, type PriceBook } from './priceBook'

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

  it('keeps chart time strictly increasing', () => {
    let book: PriceBook = {}
    book = applyTicker(book, tick('100', 10))
    book = applyTicker(book, tick('101', 10)) // same second replaces
    book = applyTicker(book, tick('99', 9)) // older is dropped from the chart
    book = applyTicker(book, tick('102', 11))
    expect(book.BTCUSD.history).toEqual([
      { time: 10, value: 101 },
      { time: 11, value: 102 },
    ])
  })

  it('caps the history', () => {
    const tickers = Array.from({ length: MAX_HISTORY + 5 }, (_, i) => tick(String(i), i))
    const book = applyTickers({}, tickers)
    expect(book.BTCUSD.history).toHaveLength(MAX_HISTORY)
    expect(book.BTCUSD.history[0].time).toBe(5)
  })

  it('uses the current time when the exchange sent none', () => {
    const book = applyTicker({}, { ...tick('100', 0), timestamp: null }, 42_500)
    expect(book.BTCUSD.history).toEqual([{ time: 42, value: 100 }])
  })
})
