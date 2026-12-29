import { ColorType, createChart, LineSeries, LineStyle } from 'lightweight-charts'
import { useEffect, useRef } from 'react'
import type { CurvePoint } from '../api/researchTypes'
import { toChartTime } from '../lib/chartTime'

/**
 * A strategy's running total in R after fees (Lightweight Charts, ADR-0017). The part before
 * {@code split} (training months) is grey; the unseen months after it are green when they gained
 * and red when they lost, so the honest part of the result stands out.
 *
 * @param points running total, oldest first (epoch seconds)
 * @param split start of the unseen months, ISO time
 */
export function RCurveChart({ points, split }: { points: CurvePoint[]; split: string }) {
  const containerRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!containerRef.current || points.length < 2) {
      return
    }
    const chart = createChart(containerRef.current, {
      autoSize: true,
      layout: { background: { type: ColorType.Solid, color: 'transparent' }, textColor: '#94a3b8' },
      grid: { vertLines: { color: '#1e293b' }, horzLines: { color: '#1e293b' } },
      timeScale: { borderColor: '#334155', timeVisible: false },
      rightPriceScale: { borderColor: '#334155' },
    })
    const splitT = toChartTime(Math.floor(Date.parse(split) / 1000))
    let last = 0
    const data = points.map((p) => {
      const t = Math.max(p.t, last + 1)
      last = t
      return { time: toChartTime(t), value: p.r }
    })
    const before = data.filter((d) => d.time <= splitT)
    const after = data.filter((d) => d.time >= (before.at(-1)?.time ?? 0))
    const gained = after.length > 1 && after[after.length - 1].value >= after[0].value
    chart
      .addSeries(LineSeries, { color: '#64748b', lineWidth: 2, priceLineVisible: false })
      .setData(before)
    const unseen = chart.addSeries(LineSeries, {
      color: gained ? '#34d399' : '#fb7185',
      lineWidth: 2,
      priceLineVisible: false,
    })
    unseen.setData(after)
    unseen.createPriceLine({
      price: 0,
      color: '#475569',
      lineStyle: LineStyle.Dashed,
      lineWidth: 1,
      axisLabelVisible: false,
    })
    chart.timeScale().fitContent()
    return () => chart.remove()
  }, [points, split])

  return (
    <div
      ref={containerRef}
      className="h-44 w-full"
      aria-label="Running total in R: grey is training, colour is the unseen months"
    />
  )
}
