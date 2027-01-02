/** Drawing area in units of the picture, not pixels. */
const WIDTH = 120
const HEIGHT = 32
const PAD = 2

/**
 * A small line of an option's prices, without axes: the numbers stand beside it.
 *
 * @param prices oldest first
 * @param tone text colour class of the line
 * @param label what it shows, for screen readers
 * @param base price drawn as a dashed line, for example where the trade started
 */
export function PriceLine({
  prices,
  tone,
  label,
  base,
  className = 'h-8 w-28',
}: {
  prices: readonly number[]
  tone: string
  label: string
  base?: number
  className?: string
}) {
  if (prices.length < 2) return <span aria-hidden="true" className={`block ${className}`} />
  const all = base === undefined ? prices : [...prices, base]
  const low = Math.min(...all)
  const range = Math.max(...all) - low || 1
  const y = (p: number) => HEIGHT - PAD - ((p - low) / range) * (HEIGHT - 2 * PAD)
  const points = prices
    .map((p, i) => `${((i / (prices.length - 1)) * WIDTH).toFixed(1)},${y(p).toFixed(1)}`)
    .join(' ')
  return (
    <svg
      role="img"
      aria-label={label}
      viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
      preserveAspectRatio="none"
      className={`${className} ${tone}`}
    >
      {base !== undefined && (
        <line
          x1="0"
          x2={WIDTH}
          y1={y(base)}
          y2={y(base)}
          className="stroke-slate-600"
          strokeDasharray="3 3"
          vectorEffect="non-scaling-stroke"
        />
      )}
      <polyline
        points={points}
        fill="none"
        stroke="currentColor"
        strokeWidth="1.5"
        vectorEffect="non-scaling-stroke"
      />
    </svg>
  )
}
