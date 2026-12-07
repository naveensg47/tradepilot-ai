import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchCandles } from '../api/marketApi'
import type { ChartTimeframe, Ticker } from '../api/types'
import { applyTick, toBars, type Bar } from '../lib/candles'

/** What {@link useChartBars} returns. */
export interface ChartBars {
  bars: readonly Bar[]
  loading: boolean
  error: Error | null
}

/**
 * Candle history for a chart, kept moving by live prices.
 *
 * 1. Loads recent closed candles from the backend, so the chart opens with history instead of only
 *    the ticks seen since the page opened.
 * 2. Folds every live price into the newest candle (see applyTick).
 * 3. Reloads the history every minute, which replaces the tick-built candle with the exchange's
 *    real one once it closes (correct open, high, low and volume).
 *
 * @param symbol instrument
 * @param timeframe candle size
 * @param ticker latest live price of the instrument, if any
 * @param limit number of candles to load
 */
export function useChartBars(
  symbol: string,
  timeframe: ChartTimeframe,
  ticker: Ticker | undefined,
  limit = 300,
): ChartBars {
  const query = useQuery({
    queryKey: ['market', 'candles', symbol, timeframe, limit],
    queryFn: () => fetchCandles(symbol, timeframe, limit),
    refetchInterval: 60_000,
  })
  // Derived state, updated during render instead of in effects (React's "adjust state when an
  // input changes" pattern): new history replaces the bars, then the latest tick is folded in.
  const data = query.data
  const price = ticker?.lastPrice
  const tickKey = price == null ? null : `${price}@${ticker?.timestamp ?? ''}`
  const [state, setState] = useState<{
    source: typeof data
    tickKey: string | null
    bars: readonly Bar[]
  }>({ source: undefined, tickKey: null, bars: [] })
  if (state.source !== data || state.tickKey !== tickKey) {
    let bars = state.source === data ? state.bars : data ? toBars(data) : []
    // A tick without an exchange time cannot be placed in a candle, so it is skipped.
    const time = ticker?.timestamp ? Date.parse(ticker.timestamp) : Number.NaN
    if (price != null && !Number.isNaN(time)) {
      bars = applyTick(bars, Number(price), Math.floor(time / 1000), timeframe)
    }
    setState({ source: data, tickKey, bars })
  }
  const bars = state.bars

  return { bars, loading: query.isPending, error: query.error }
}
