import {
  ColorType,
  createChart,
  LineSeries,
  type IChartApi,
  type ISeriesApi,
  type UTCTimestamp,
} from 'lightweight-charts'
import { useEffect, useRef } from 'react'
import type { PricePoint } from '../lib/priceBook'

/** Up to this many points (five minutes) the chart keeps all of them in view. */
const AUTO_FIT_POINTS = 300

/** Props of {@link PriceChart}. */
interface PriceChartProps {
  symbol: string
  points: readonly PricePoint[]
}

/**
 * Live line chart of the last price, drawn with TradingView Lightweight Charts (open source,
 * canvas-based, built for financial data).
 *
 * The chart is an imperative library, so React creates it once in an effect and keeps it in a ref;
 * later renders only push new data into the existing series instead of rebuilding the chart.
 */
export function PriceChart({ symbol, points }: PriceChartProps) {
  const containerRef = useRef<HTMLDivElement>(null)
  const chartRef = useRef<IChartApi | null>(null)
  const seriesRef = useRef<ISeriesApi<'Line'> | null>(null)

  // Create the chart once and dispose of it when the component unmounts.
  useEffect(() => {
    if (!containerRef.current) {
      return
    }
    const chart = createChart(containerRef.current, {
      autoSize: true,
      layout: {
        background: { type: ColorType.Solid, color: 'transparent' },
        textColor: '#94a3b8',
      },
      grid: { vertLines: { color: '#1e293b' }, horzLines: { color: '#1e293b' } },
      timeScale: { timeVisible: true, secondsVisible: true },
    })
    chartRef.current = chart
    seriesRef.current = chart.addSeries(LineSeries, { color: '#38bdf8', lineWidth: 2 })
    return () => {
      chart.remove()
      chartRef.current = null
      seriesRef.current = null
    }
  }, [])

  // Replace the data on every update (at most 600 points, cheap for the library). While the
  // history is short, keep the whole of it in view; after that the user can pan and zoom freely.
  useEffect(() => {
    seriesRef.current?.setData(
      points.map((point) => ({ time: point.time as UTCTimestamp, value: point.value })),
    )
    if (points.length <= AUTO_FIT_POINTS) {
      chartRef.current?.timeScale().fitContent()
    }
  }, [points])

  // Re-fit the visible range when the user switches instrument.
  useEffect(() => {
    chartRef.current?.timeScale().fitContent()
  }, [symbol])

  return (
    <section className="rounded-xl border border-slate-800 bg-slate-900/60 p-4">
      <h2 className="mb-2 text-sm font-medium text-slate-400">
        {symbol} last price, live (since this page opened)
      </h2>
      <div ref={containerRef} className="h-72 w-full" />
    </section>
  )
}
