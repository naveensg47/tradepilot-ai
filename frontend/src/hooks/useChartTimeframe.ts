import { useCallback, useState } from 'react'
import type { ChartTimeframe } from '../api/types'
import { CHART_TIMEFRAMES } from '../lib/candles'

/** localStorage key of the chart timeframe the trader picked last. */
export const CHART_TIMEFRAME_KEY = 'tradepilot.chart.timeframe'

/** The autopilot trades 15-minute candles, so charts open there until the trader picks another. */
export const DEFAULT_CHART_TIMEFRAME: ChartTimeframe = '15m'

/** Reads the saved timeframe, falling back to the default when none or an unknown one is saved. */
function savedTimeframe(): ChartTimeframe {
  try {
    const saved = localStorage.getItem(CHART_TIMEFRAME_KEY)
    return CHART_TIMEFRAMES.find((tf) => tf === saved) ?? DEFAULT_CHART_TIMEFRAME
  } catch {
    return DEFAULT_CHART_TIMEFRAME
  }
}

/**
 * The chart's timeframe, remembered across visits like TradingView does: pick 5m once and every
 * chart opens on 5m until you pick another.
 *
 * @returns the timeframe and a setter that also saves it
 */
export function useChartTimeframe(): [ChartTimeframe, (timeframe: ChartTimeframe) => void] {
  const [timeframe, setState] = useState<ChartTimeframe>(savedTimeframe)
  const setTimeframe = useCallback((next: ChartTimeframe) => {
    setState(next)
    try {
      localStorage.setItem(CHART_TIMEFRAME_KEY, next)
    } catch {
      // Private mode or full storage: the choice still applies until the page closes.
    }
  }, [])
  return [timeframe, setTimeframe]
}
