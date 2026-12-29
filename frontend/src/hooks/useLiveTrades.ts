import { useQuery } from '@tanstack/react-query'
import { useMemo } from 'react'
import { fetchRunningTrades } from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { liveTradesOn, mainTrade, type LiveTradeResult } from '../lib/liveTrade'
import { livePnl } from '../lib/money'
import { positionQuote } from '../lib/positionQuote'
import { useInstruments } from './useInstruments'
import { useNow } from './useNow'
import { useSharedLivePrices } from './useSharedLivePrices'

/** The trade manager moves stops within seconds, so running trades are refreshed this often. */
export const LIVE_TRADES_POLL_MS = 5_000

/** What {@link useLiveTrades} returns. */
export interface LiveTrades {
  /** Waiting and open trades of the instrument, newest first; empty while they cannot be refreshed. */
  trades: Trade[]
  /** The same trades, each with its profit or loss at the live price. */
  results: LiveTradeResult[]
  /** The trade that gets the shaded boxes; undefined without a running trade. */
  main: Trade | undefined
  /** True when trades could not be refreshed: nothing is drawn rather than something old. */
  unavailable: boolean
  /** The clock used, refreshed every second. */
  now: number
}

/**
 * The trades running on one instrument, whichever part of the app opened them, with their profit or
 * loss now. Every chart page uses this one hook, so they all show the same trades (ADR-0159).
 *
 * @param symbol instrument
 */
export function useLiveTrades(symbol: string): LiveTrades {
  const now = useNow()
  const live = useSharedLivePrices()
  const contractValue = useInstruments()[symbol]?.contractValue
  const query = useQuery({
    queryKey: ['autopilot', 'trades', 'live'],
    queryFn: fetchRunningTrades,
    refetchInterval: LIVE_TRADES_POLL_MS,
  })
  const unavailable =
    query.isError ||
    (query.isSuccess &&
      (now - query.dataUpdatedAt > 2 * LIVE_TRADES_POLL_MS || query.dataUpdatedAt > now + 1000))
  // Kept the same between refreshes, so the chart redraws its lines only when a trade changed.
  const trades = useMemo(
    () => (unavailable ? [] : liveTradesOn(query.data ?? [], symbol)),
    [query.data, unavailable, symbol],
  )
  const results = trades.map((trade) => ({
    trade,
    pnl: livePnl(trade, positionQuote(live, symbol, now, trade.openedAt), contractValue),
  }))
  return { trades, results, main: mainTrade(trades), unavailable, now }
}
