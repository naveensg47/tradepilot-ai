import { AreaSeries, ColorType, createChart } from 'lightweight-charts'
import { useEffect, useRef } from 'react'
import type { EquityPoint } from '../api/backtestTypes'
import { toChartTime } from '../lib/chartTime'

/**
 * The balance after each simulated trade as an area chart (Lightweight Charts, ADR-0017). Points
 * that share a second are nudged apart, because the chart needs strictly rising times.
 *
 * @param points balance points, oldest first
 */
export function EquityChart({ points }: { points: EquityPoint[] }) {
  const containerRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!containerRef.current) {
      return
    }
    const chart = createChart(containerRef.current, {
      autoSize: true,
      layout: { background: { type: ColorType.Solid, color: 'transparent' }, textColor: '#94a3b8' },
      grid: { vertLines: { color: '#1e293b' }, horzLines: { color: '#1e293b' } },
      timeScale: { borderColor: '#334155', timeVisible: true, secondsVisible: false },
      rightPriceScale: { borderColor: '#334155' },
    })
    const rising = points.length > 1 && points[points.length - 1].equity >= points[0].equity
    const series = chart.addSeries(AreaSeries, {
      lineColor: rising ? '#34d399' : '#fb7185',
      topColor: rising ? 'rgba(52, 211, 153, 0.25)' : 'rgba(251, 113, 133, 0.25)',
      bottomColor: 'rgba(15, 23, 42, 0)',
      lineWidth: 2,
      priceLineVisible: false,
    })
    let last = 0
    series.setData(
      points.map((p) => {
        const t = Math.max(Math.floor(Date.parse(p.at) / 1000), last + 1)
        last = t
        return { time: toChartTime(t), value: p.equity }
      }),
    )
    chart.timeScale().fitContent()
    return () => chart.remove()
  }, [points])

  return <div ref={containerRef} className="h-56 w-full" aria-label="Balance after each trade" />
}
