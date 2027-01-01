import type { TradeType } from './autopilotTypes'
import { getAuthJson } from './http'
import type {
  IndexBreadth,
  IndexCandles,
  Indexes,
  IndexInterval,
  IndexOptionChain,
  IndexState,
  IndexSummary,
  IndexTrade,
} from './indexesTypes'

const BASE = '/api/v1/indexes'

/** What the daily rule waits for on each index (ADR-0195). */
export function fetchIndexes(): Promise<Indexes> {
  return getAuthJson<Indexes>(BASE)
}

/** Where one index stands today. */
export function fetchIndexState(market: string): Promise<IndexState> {
  return getAuthJson<IndexState>(`${BASE}/state?market=${market}`)
}

/** Candles of one index. */
export function fetchIndexCandles(market: string, interval: IndexInterval): Promise<IndexCandles> {
  return getAuthJson<IndexCandles>(`${BASE}/candles?market=${market}&interval=${interval}`)
}

/** Options near the price of one index. */
export function fetchOptionChain(market: string): Promise<IndexOptionChain> {
  return getAuthJson<IndexOptionChain>(`${BASE}/option-chain?market=${market}`)
}

/**
 * Paper trades, newest first.
 *
 * @param filter one type, and the first and last day (ISO dates); all when left out
 */
export function fetchIndexTrades(
  filter: { type?: TradeType; from?: string; to?: string } = {},
): Promise<IndexTrade[]> {
  const query = new URLSearchParams(Object.entries(filter).filter(([, value]) => value)).toString()
  return getAuthJson<IndexTrade[]>(`${BASE}/trades${query && `?${query}`}`)
}

/** Results per trade type. */
export function fetchIndexSummary(): Promise<IndexSummary> {
  return getAuthJson<IndexSummary>(`${BASE}/summary`)
}

/** Sector and share moves. */
export function fetchIndexBreadth(): Promise<IndexBreadth> {
  return getAuthJson<IndexBreadth>(`${BASE}/breadth`)
}
