import type { NewsOutlook, NewsSide } from '../api/autopilotTypes'
import { assetName } from '../lib/decisions'
import { moveText } from '../lib/newsImpact'

/** The two results a release can have, in reading order. */
const SIDES = [
  { side: 'ABOVE', label: 'Higher than forecast' },
  { side: 'BELOW', label: 'Lower than forecast' },
] as const

/**
 * What either result of a coming release usually does to prices in the first 15 minutes
 * (ADR-0210), in points at today's price.
 *
 * @param outlook the release, its forecast and its measured past
 * @param priceOf the price now of a market, or null
 */
export function NewsSides({
  outlook,
  priceOf,
}: {
  outlook: NewsOutlook
  priceOf: (symbol: string) => number | null
}) {
  return (
    <div className="space-y-2">
      <p className="text-sm text-slate-300">
        {outlook.title.replace(/^US /, '')}: forecast {outlook.forecast ?? 'not out yet'}
        {outlook.previous && `, last time ${outlook.previous}`}
      </p>
      <dl className="grid gap-3 sm:grid-cols-2">
        {SIDES.map(({ side, label }) => (
          <div key={side} className="rounded-lg bg-slate-900/60 p-3">
            <dt className="text-xs text-slate-400">{label}</dt>
            {outlook.sides
              .filter((s) => s.side === side)
              .map((s) => (
                <SideLine key={s.symbol} side={s} price={priceOf(s.symbol)} />
              ))}
          </div>
        ))}
      </dl>
    </div>
  )
}

/** One market: which way it usually went, how far, and how often. */
function SideLine({ side: s, price }: { side: NewsSide; price: number | null }) {
  const name = assetName(s.symbol)
  if (s.usual === 'UNCLEAR') {
    return <dd className="mt-1 text-sm text-slate-400">{name}: no clear direction</dd>
  }
  const up = s.usual === 'UP'
  return (
    <dd className="mt-1 text-sm text-slate-300 tabular-nums">
      {name}:{' '}
      <span className={`font-semibold ${up ? 'text-emerald-300' : 'text-rose-300'}`}>
        usually {up ? 'up' : 'down'} {moveText(s.middle15, price)}
      </span>{' '}
      <span className="text-xs text-slate-400">
        {up ? s.up15 : s.releases - s.up15} of {s.releases} times
      </span>
    </dd>
  )
}
