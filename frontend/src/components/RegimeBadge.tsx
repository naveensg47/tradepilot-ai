import type { MarketRegime } from '../api/insightsTypes'
import { REGIME_LABELS } from '../lib/decisions'

const COLOURS: Readonly<Record<MarketRegime, string>> = {
  TRENDING_UP: 'bg-emerald-500/15 text-emerald-300',
  TRENDING_DOWN: 'bg-rose-500/15 text-rose-300',
  RANGING: 'bg-slate-500/20 text-slate-300',
  CHAOTIC: 'bg-amber-500/15 text-amber-300',
}

/** Pill showing the market regime the classifier gave a candle (ADR-0015). */
export function RegimeBadge({ regime }: { regime: MarketRegime | null }) {
  if (!regime) {
    return null
  }
  return (
    <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${COLOURS[regime]}`}>
      {REGIME_LABELS[regime]}
    </span>
  )
}
