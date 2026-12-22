import type { Trade } from '../api/autopilotTypes'
import { tradeLadder, type LadderStep } from '../lib/tradeLadder'

/** Names closer together than this, in percent of the line, would overlap; the later one is left out. */
const LABEL_GAP = 11

/** The steps whose names fit next to each other; the first and last are always kept. */
function spacedOut(steps: readonly LadderStep[]): LadderStep[] {
  const kept: LadderStep[] = []
  for (const step of steps) {
    const fromLast = step.percent - (kept.at(-1)?.percent ?? -Infinity)
    const isEnd = step.percent === 100
    if (isEnd || (fromLast >= LABEL_GAP && 100 - step.percent >= LABEL_GAP)) {
      kept.push(step)
    }
  }
  return kept
}

/**
 * A trade as one line from its stop (left) to its last target (right), with the entry and targets
 * marked and the live price on it (ADR-0123). The bar from the entry to the price is green while
 * winning and red while losing. Decorative: the same prices are written next to it.
 */
export function TradeLadder({
  trade,
  last,
  labels = false,
}: {
  trade: Trade
  /** The newest price, or null when it is not fresh; then only the plan is drawn. */
  last: number | null
  /** Whether to name the steps above the line. */
  labels?: boolean
}) {
  const ladder = tradeLadder(trade, last)
  if (!ladder) {
    return null
  }
  const named = spacedOut(ladder.steps)
  const { entry, now, winning } = ladder
  return (
    <div aria-hidden className="trade-ladder" data-testid="trade-ladder">
      {labels && (
        <div className="trade-ladder-labels">
          {named.map((s) => (
            <span
              key={s.label}
              style={{
                left: `${s.percent}%`,
                transform: `translateX(-${s.percent === 0 ? 0 : s.percent === 100 ? 100 : 50}%)`,
              }}
            >
              {s.label}
            </span>
          ))}
        </div>
      )}
      <div className="trade-ladder-track">
        {now !== null && (
          <i
            className={winning ? 'bg-emerald-400' : 'bg-rose-400'}
            style={{ left: `${Math.min(entry, now)}%`, width: `${Math.abs(now - entry)}%` }}
          />
        )}
        {ladder.steps.map((s) => (
          <span key={s.label} style={{ left: `${s.percent}%` }} />
        ))}
        {now !== null && (
          <b
            className={winning ? 'text-emerald-400' : 'text-rose-400'}
            style={{ left: `${now}%` }}
          />
        )}
      </div>
    </div>
  )
}
