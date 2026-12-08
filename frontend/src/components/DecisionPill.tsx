import type { DecisionSummary } from '../api/insightsTypes'
import { decisionTitle } from '../lib/decisions'

/**
 * Coloured pill with what the AI did: green "Buy", red "Sell" or grey "No trade". The first thing a
 * trader's eye looks for in a list of decisions.
 */
export function DecisionPill({ decision }: { decision: DecisionSummary }) {
  const colour =
    decision.outcome !== 'SIGNAL'
      ? 'bg-slate-500/20 text-slate-300'
      : decision.direction === 'SHORT'
        ? 'bg-rose-500/15 text-rose-300'
        : 'bg-emerald-500/15 text-emerald-300'
  return (
    <span className={`rounded-full px-2 py-0.5 text-xs font-semibold ${colour}`}>
      {decisionTitle(decision)}
    </span>
  )
}
