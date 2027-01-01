import { useQueries, useQuery } from '@tanstack/react-query'
import type { TradeType } from '../api/autopilotTypes'
import {
  fetchIndexBreadth,
  fetchIndexCandles,
  fetchIndexes,
  fetchIndexState,
  fetchIndexSummary,
  fetchIndexTrades,
  fetchOptionChain,
} from '../api/indexesApi'
import type { IndexInterval } from '../api/indexesTypes'
import { INDEX_MARKETS, indiaDay } from '../lib/indexes'

/**
 * The Zerodha pages' data (ADR-0199). One hook per answer, so two pages that show the same thing
 * share one request and can never disagree. All of it is read only.
 */

/** Prices are asked for this often; the free feed has a new one about every minute. */
const PRICES_MS = 15_000
const TRADES_MS = 15_000
const SLOW_MS = 60_000

/** Where every index stands today, in the order of {@link INDEX_MARKETS}. */
export function useIndexStates() {
  return useQueries({
    queries: INDEX_MARKETS.map(({ key }) => ({
      queryKey: ['indexes', 'state', key],
      queryFn: () => fetchIndexState(key),
      refetchInterval: PRICES_MS,
    })),
  })
}

/** Where one index stands today. */
export function useIndexState(market: string) {
  return useQuery({
    queryKey: ['indexes', 'state', market],
    queryFn: () => fetchIndexState(market),
    refetchInterval: PRICES_MS,
  })
}

/** Candles of one index, the newest still moving. */
export function useIndexCandles(market: string, interval: IndexInterval) {
  return useQuery({
    queryKey: ['indexes', 'candles', market, interval],
    queryFn: () => fetchIndexCandles(market, interval),
    refetchInterval: PRICES_MS,
  })
}

/** Options near the price. */
export function useOptionChain(market: string) {
  return useQuery({
    queryKey: ['indexes', 'option-chain', market],
    queryFn: () => fetchOptionChain(market),
    refetchInterval: PRICES_MS,
  })
}

/** Days of trades that Home, Charts and the account choice ask for; no trade runs longer. */
const RECENT_DAYS = 45

/** The day that is this many days before today, in India. */
export function daysAgo(days: number): string {
  return indiaDay(Date.now() - days * 86_400_000)
}

/** Running paper trades and those of the last weeks, newest first. */
export function useRecentIndexTrades() {
  return useIndexTrades({ from: daysAgo(RECENT_DAYS) })
}

/** Paper trades, newest first. The days are those on which a trade was opened. */
export function useIndexTrades(filter: { type?: TradeType; from?: string; to?: string } = {}) {
  return useQuery({
    queryKey: ['indexes', 'trades', filter],
    queryFn: () => fetchIndexTrades(filter),
    refetchInterval: TRADES_MS,
  })
}

/** Results per trade type. */
export function useIndexSummary() {
  return useQuery({
    queryKey: ['indexes', 'summary'],
    queryFn: fetchIndexSummary,
    refetchInterval: TRADES_MS,
  })
}

/** Sector and share moves. */
export function useIndexBreadth() {
  return useQuery({
    queryKey: ['indexes', 'breadth'],
    queryFn: fetchIndexBreadth,
    refetchInterval: SLOW_MS,
  })
}

/** What the daily rule waits for. */
export function useIndexes() {
  return useQuery({ queryKey: ['indexes'], queryFn: fetchIndexes, refetchInterval: SLOW_MS })
}
