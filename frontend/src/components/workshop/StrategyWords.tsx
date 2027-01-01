import type { StrategyCard } from '../../api/workshopTypes'

/** When a strategy trades and when it closes, in plain words. */
export function StrategyWords({ card }: { card: StrategyCard }) {
  return (
    <div className="space-y-1 text-sm">
      <p className="text-slate-200">{card.entry}</p>
      <p className="text-slate-400">{card.exit}</p>
    </div>
  )
}
