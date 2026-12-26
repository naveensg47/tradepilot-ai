import { Link } from 'react-router'
import type { MarketClosure } from '../api/insightsTypes'
import { closureLines } from '../lib/quietMarkets'

/**
 * Says once that a market is closed and when the AI starts again, in place of a "No trade" entry
 * for every candle (ADR-0119, amendment 1). Hidden while every market is open.
 */
export function MarketClosedNote({ closures }: { closures: readonly MarketClosure[] }) {
  if (closures.length === 0) {
    return null
  }
  return (
    <div
      role="status"
      aria-label="Market closed"
      className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm text-amber-100"
    >
      {closureLines(closures).map((line) => (
        <p key={line}>{line}</p>
      ))}
      <p className="mt-1 text-xs text-amber-200/80">
        Open trades are still looked after.{' '}
        <Link to="/settings/quiet-markets" className="text-sky-300 hover:underline">
          Change weekends and holidays
        </Link>
      </p>
    </div>
  )
}
