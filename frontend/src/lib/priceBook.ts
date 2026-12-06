import type { Ticker } from '../api/types'

/** One point of the live chart: Unix time in seconds and the last price. */
export interface PricePoint {
  time: number
  value: number
}

/** Which way the last price moved on the latest update. */
export type Direction = 'up' | 'down' | 'flat'

/** Everything the UI knows about one instrument. */
export interface SymbolState {
  ticker: Ticker
  direction: Direction
  /** Increments whenever the last price changes; used as a React key to replay the flash. */
  changeCount: number
  /** Recent prices for the chart, oldest first, at most one point per second. */
  history: PricePoint[]
}

/** Live state of all instruments, keyed by symbol. */
export type PriceBook = Readonly<Record<string, SymbolState>>

/** Points kept per symbol: ten minutes at one tick per second. */
export const MAX_HISTORY = 600

/**
 * Converts a ticker's exchange time to whole Unix seconds (the chart's time unit).
 *
 * @param ticker price update
 * @param nowMillis fallback when the exchange sent no timestamp
 */
function toSeconds(ticker: Ticker, nowMillis: number): number {
  const parsed = ticker.timestamp ? Date.parse(ticker.timestamp) : Number.NaN
  return Math.floor((Number.isNaN(parsed) ? nowMillis : parsed) / 1000)
}

/**
 * Appends a point, keeping time strictly increasing as the chart library requires: a point in the
 * same second replaces the previous one, an older point is dropped.
 */
function appendPoint(history: PricePoint[], point: PricePoint): PricePoint[] {
  const last = history.at(-1)
  if (last && point.time < last.time) {
    return history
  }
  const base = last && point.time === last.time ? history.slice(0, -1) : history
  const next = [...base, point]
  return next.length > MAX_HISTORY ? next.slice(next.length - MAX_HISTORY) : next
}

/**
 * Applies one price update and returns a new book (the old one is never mutated, which is what
 * lets React detect the change).
 *
 * @param book current state
 * @param ticker the update
 * @param nowMillis current time, injectable for tests
 * @returns the next state
 */
export function applyTicker(book: PriceBook, ticker: Ticker, nowMillis = Date.now()): PriceBook {
  const previous = book[ticker.symbol]
  const price = Number(ticker.lastPrice)
  const previousPrice = previous ? Number(previous.ticker.lastPrice) : price
  const changed = price !== previousPrice
  const direction: Direction = !changed
    ? (previous?.direction ?? 'flat')
    : price > previousPrice
      ? 'up'
      : 'down'
  const history = Number.isFinite(price)
    ? appendPoint(previous?.history ?? [], { time: toSeconds(ticker, nowMillis), value: price })
    : (previous?.history ?? [])
  return {
    ...book,
    [ticker.symbol]: {
      ticker,
      direction,
      changeCount: (previous?.changeCount ?? 0) + (changed ? 1 : 0),
      history,
    },
  }
}

/**
 * Applies a list of prices, for example the REST snapshot loaded on page open.
 *
 * @param book current state
 * @param tickers prices to apply in order
 * @param nowMillis current time, injectable for tests
 */
export function applyTickers(
  book: PriceBook,
  tickers: readonly Ticker[],
  nowMillis = Date.now(),
): PriceBook {
  return tickers.reduce((next, ticker) => applyTicker(next, ticker, nowMillis), book)
}
