import type { MarketRadar } from '../api/types'
import { useNow } from '../hooks/useNow'
import { formatAge } from '../lib/format'

const titles = {
  BOTH_SWEPT: 'Both edges swept',
  ABOVE_RANGE: 'Closed above',
  BELOW_RANGE: 'Closed below',
  FAILED_BREAK_HIGH: 'High rejected',
  FAILED_BREAK_LOW: 'Low rejected',
  INSIDE: 'Inside range',
}
export function RangeStrip({ range: r }: { range: MarketRadar['range'] }) {
  const now = useNow(5000)
  if (!r) return <p className="text-xs text-slate-400">Prior hour comparison unavailable</p>
  const age = now - Date.parse(r.closedAt)
  const low = Number(r.low),
    high = Number(r.high),
    close = Number(r.close)
  const start = Math.min(low, close),
    width = Math.max(high, close) - start
  const x = (price: number) => (100 * (price - start)) / width + '%'
  return (
    <section
      aria-label="Previous hour range"
      className="rounded-lg border border-slate-800 bg-slate-950/70 p-3 text-xs text-slate-300"
    >
      <div className="flex flex-wrap justify-between gap-2">
        <strong className="text-cyan-200">{titles[r.state]}</strong>
        <span>
          5m close {r.close} · {formatAge(r.closedAt, now)}
        </span>
      </div>
      {!(age >= 0 && age < 300000) && <p className="text-amber-300">Latest close unconfirmed</p>}
      <div aria-hidden className="relative mx-1 my-3 h-1 rounded bg-slate-700">
        <div
          className="absolute h-full bg-cyan-700"
          style={{ left: x(low), width: ((high - low) / width) * 100 + '%' }}
        />
        <span
          className="absolute -top-1 h-3 w-1 -translate-x-1/2 rounded bg-cyan-100"
          style={{ left: x(close) }}
        />
      </div>
      <div className="flex flex-wrap justify-between gap-1 tabular-nums">
        <span>Prior hour low {r.low}</span>
        <span>High {r.high}</span>
      </div>
      {r.rangeMultiple && (
        <p className="mt-2 text-slate-400">5m span {r.rangeMultiple}× prior hour average</p>
      )}
    </section>
  )
}
