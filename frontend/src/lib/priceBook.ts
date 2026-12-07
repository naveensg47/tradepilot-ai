import type { Ticker } from '../api/types'

/** Which way the last price moved on the latest update. */
export type Direction = 'up' | 'down' | 'flat'

/** Everything the UI knows about one instrument. */
export interface SymbolState {
  ticker: Ticker
  direction: Direction
  /** Increments whenever the last price changes; used as a React key to replay the flash. */
  changeCount: number
  /**
   * Milliseconds from the exchange's timestamp to this browser receiving the live update, or null
   * when unknown (no timestamp, or the price came from the REST snapshot, which is not live).
   */
  delayMs: number | null
}

/** Live state of all instruments, keyed by symbol. */
export type PriceBook = Readonly<Record<string, SymbolState>>

/**
 * Applies one price update and returns a new book (the old one is never mutated, which is what
 * lets React detect the change).
 *
 * @param book current state
 * @param ticker the update
 * @param receivedAt when a live update arrived (epoch ms); omit for REST snapshots, which keep the
 *   last measured delay
 * @returns the next state
 */
export function applyTicker(book: PriceBook, ticker: Ticker, receivedAt?: number): PriceBook {
  const previous = book[ticker.symbol]
  const price = Number(ticker.lastPrice)
  const previousPrice = previous ? Number(previous.ticker.lastPrice) : price
  const changed = price !== previousPrice
  const direction: Direction = !changed
    ? (previous?.direction ?? 'flat')
    : price > previousPrice
      ? 'up'
      : 'down'
  return {
    ...book,
    [ticker.symbol]: {
      ticker,
      direction,
      changeCount: (previous?.changeCount ?? 0) + (changed ? 1 : 0),
      delayMs:
        receivedAt === undefined ? (previous?.delayMs ?? null) : measureDelay(ticker, receivedAt),
    },
  }
}

/**
 * Applies a list of prices, for example the REST snapshot loaded on page open.
 *
 * @param book current state
 * @param tickers prices to apply in order
 */
export function applyTickers(book: PriceBook, tickers: readonly Ticker[]): PriceBook {
  return tickers.reduce((next, ticker) => applyTicker(next, ticker), book)
}

/**
 * Exchange-to-browser delay of one live update. Clamped at zero, because a browser clock a little
 * behind the exchange's would otherwise show a negative delay.
 */
function measureDelay(ticker: Ticker, receivedAt: number): number | null {
  const at = ticker.timestamp ? Date.parse(ticker.timestamp) : Number.NaN
  return Number.isNaN(at) ? null : Math.max(0, receivedAt - at)
}
