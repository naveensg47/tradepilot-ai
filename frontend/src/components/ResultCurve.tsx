import { formatWhen } from '../lib/format'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import type { EquityPoint } from '../api/reportsTypes'
import { formatSignedUsd } from '../lib/money'
import { tradePath } from '../lib/trades'
import { equityPath, periodDrawdown } from '../lib/reports'

/**
 * The running result, trade by trade, with a switch to the fall from the highest point. Pointing at
 * the chart or moving the slider shows one trade.
 *
 * @param points result after each trade, oldest first; at least one
 * @param opens whether the trades have a page of their own, so a click opens the one pointed at
 *   (ADR-0171); off for the trader's uploaded trades
 * @param format writes an amount in the account's currency; dollars when left out
 * @param up whether the period ended with a profit, which sets the colour of the line
 */
export function ResultCurve({
  points: all,
  up: profit,
  opens = false,
  format = formatSignedUsd,
}: {
  points: EquityPoint[]
  up: boolean
  opens?: boolean
  format?: (value: number) => string
}) {
  const navigate = useNavigate()
  const width = 800
  const height = 160
  const [drawdown, setDrawdown] = useState(false)
  const [selected, setSelected] = useState<number | null>(null)
  const points = drawdown ? periodDrawdown(all) : all
  const last = points.length - 1
  const index = Math.min(selected ?? last, last)
  const point = points[index]
  const x = (width * (index + 1)) / points.length
  const { path, zeroY } = equityPath(points, width, height)
  const up = !drawdown && profit
  const caption =
    index === -1
      ? `Period open · ${format(0)}`
      : 'Trade #' +
        point.tradeId +
        ' · ' +
        formatWhen(point.at) +
        ' · ' +
        format(point.cumulativePnl)
  return (
    <section aria-label="Running result" className="surface curve-panel">
      <div className="workspace-title">
        <h2>Running result, trade by trade</h2>
        <div className="segments">
          <button aria-pressed={!drawdown} onClick={() => setDrawdown(false)}>
            Net P&amp;L
          </button>
          <button aria-pressed={drawdown} onClick={() => setDrawdown(true)}>
            Drawdown
          </button>
        </div>
      </div>
      <p className="text-xs text-slate-400">
        {drawdown
          ? 'Below the highest cumulative result in this period, starting at zero.'
          : 'Cumulative result after fees.'}
      </p>
      <p className="flex flex-wrap items-center gap-x-3">
        <output>{caption}</output>
        {opens && point && (
          <Link to={tradePath(point.tradeId)} className="text-xs text-sky-300 hover:underline">
            Open this trade
          </Link>
        )}
      </p>
      <svg
        aria-hidden
        viewBox={`0 0 ${width} ${height}`}
        className={`h-40 w-full ${opens && point ? 'cursor-pointer' : ''}`}
        onClick={() => opens && point && void navigate(tradePath(point.tradeId))}
        preserveAspectRatio="none"
        onPointerMove={(e) => {
          const box = e.currentTarget.getBoundingClientRect()
          setSelected(
            Math.max(-1, Math.round(((e.clientX - box.left) / box.width) * points.length) - 1),
          )
        }}
      >
        <line x1={x} x2={x} y1={0} y2={height} stroke="#aabaff" />
        <line x1={0} x2={width} y1={zeroY} y2={zeroY} stroke="#475569" strokeDasharray="4 4" />
        <path
          d={path}
          fill="none"
          stroke={up ? '#34d399' : '#fb7185'}
          strokeWidth={2}
          vectorEffect="non-scaling-stroke"
        />
      </svg>
      <input
        type="range"
        aria-label="Inspect closed trade"
        aria-valuetext={caption}
        min={-1}
        max={last}
        value={index}
        onChange={(e) => setSelected(Number(e.target.value))}
      />
    </section>
  )
}
