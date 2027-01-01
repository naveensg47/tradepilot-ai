import type { IndexCandle } from '../../api/indexesTypes'
import { indiaDay } from '../../lib/indexes'

const WIDTH = 400
const HEIGHT = 90

/**
 * The last trading day's price as a small line, with yesterday's close as a dashed line. The full
 * chart is one click away, so this one has no axis.
 *
 * @param candles 5-minute candles, oldest first
 * @param previousClose yesterday's close
 */
export function DayTrace({
  candles,
  previousClose,
}: {
  candles: readonly IndexCandle[]
  previousClose: number | null
}) {
  const newest = candles.at(-1)
  const day = newest && indiaDay(newest.time * 1000)
  const closes = candles.filter((c) => indiaDay(c.time * 1000) === day).map((c) => c.close)
  if (closes.length < 2) {
    return <div className="grid h-20 place-items-center text-sm text-slate-400">No prices yet</div>
  }
  const all = previousClose == null ? closes : [...closes, previousClose]
  const low = Math.min(...all)
  const span = Math.max(...all) - low || 1
  const y = (price: number) => 4 + (HEIGHT - 8) * (1 - (price - low) / span)
  // A full day has 75 five-minute candles, so a half-finished day fills half the width.
  const x = (i: number) => (i / Math.max(74, closes.length - 1)) * WIDTH
  const up = (closes.at(-1) ?? 0) >= (previousClose ?? closes[0])
  return (
    <svg
      role="img"
      aria-label="Price of the day"
      viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
      preserveAspectRatio="none"
      className="h-20 w-full"
    >
      {previousClose != null && (
        <line
          x1={0}
          x2={WIDTH}
          y1={y(previousClose)}
          y2={y(previousClose)}
          stroke="#64748b"
          strokeDasharray="4 4"
          vectorEffect="non-scaling-stroke"
        />
      )}
      <polyline
        points={closes.map((c, i) => `${x(i).toFixed(1)},${y(c).toFixed(1)}`).join(' ')}
        fill="none"
        stroke={up ? '#34d399' : '#fb7185'}
        strokeWidth={2}
        vectorEffect="non-scaling-stroke"
      />
    </svg>
  )
}
