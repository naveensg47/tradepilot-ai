import type { StrategyBasis } from '../api/strategyTypes'

/**
 * "Strategy: Break and retest · AI market read" with the reason under it (ADR-0129). Hover the name
 * for what the strategy waits for. Renders nothing when the strategy is unknown.
 */
export function StrategyLine({
  strategy,
  reason = false,
  explain = false,
  small = false,
  className = '',
}: {
  strategy: StrategyBasis | null | undefined
  /** Also show why this trade, in the AI's words. */
  reason?: boolean
  /** Also write out what the strategy waits for, instead of only on hover. */
  explain?: boolean
  /** Smaller text, for lists. */
  small?: boolean
  className?: string
}) {
  if (!strategy) {
    return null
  }
  return (
    <div data-testid="strategy" className={`${small ? 'text-xs' : 'text-sm'} ${className}`}>
      <p className="text-slate-400">
        Strategy:{' '}
        <span title={strategy.meaning} className="font-medium text-slate-100">
          {strategy.name}
        </span>{' '}
        · {strategy.originText}
      </p>
      {explain && <p className="text-slate-400">{strategy.meaning}</p>}
      {reason && strategy.reason && <p className="text-slate-300">Why: {strategy.reason}</p>}
    </div>
  )
}
