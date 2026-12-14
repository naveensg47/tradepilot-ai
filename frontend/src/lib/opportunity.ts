import type { FunnelStep } from '../api/reportsTypes'

/** Friendly instrument names. */
export const INSTRUMENT_NAMES: Record<string, string> = { XAUTUSD: 'Gold', BTCUSD: 'Bitcoin' }

/** Plain-language names for codes the reports return. */
const LABELS: Record<string, string> = {
  READY_TRADE: 'Ready trades (fired at a level)',
  READ: '"Enter now" reads',
  FIRED: 'Fired',
  REPLACED: 'Replaced by a newer idea',
  EXPIRED: 'Expired before the price came',
  STOPPED_OUT_FIRST: 'Price hit the stop before the entry',
  CHASED: 'Skipped: price already ran (no chasing)',
  CANCELLED: 'Cancelled by the AI',
  WAITING: 'Still waiting',
}

/**
 * A plain label for a code: a known name, an instrument name, or the code in sentence case.
 *
 * @param key status, source, symbol, skip reason or veto code
 */
export function labelOf(key: string): string {
  if (LABELS[key]) return LABELS[key]
  if (INSTRUMENT_NAMES[key]) return INSTRUMENT_NAMES[key]
  const words = key.replace(/_/g, ' ').toLowerCase().trim()
  return words.charAt(0).toUpperCase() + words.slice(1)
}

/**
 * A duration in seconds as "45 s", "3 min" or "2.5 h".
 *
 * @param seconds the duration, or null
 */
export function formatSeconds(seconds: number | null): string {
  if (seconds === null) return '–'
  if (seconds < 120) return `${seconds} s`
  if (seconds < 7200) return `${Math.round(seconds / 60)} min`
  return `${(seconds / 3600).toFixed(1)} h`
}

/**
 * A percentage with no decimals, or a dash.
 *
 * @param value percent, or null
 */
export function formatPct(value: number | null): string {
  return value === null ? '–' : `${value.toFixed(0)}%`
}

/**
 * Slippage in points with "worse"/"better" wording, where positive means worse than planned.
 *
 * @param points slippage in points, or null
 */
export function formatSlippage(points: number | null): string {
  if (points === null) return '–'
  if (points === 0) return 'exact'
  const abs = Math.abs(points)
  const text = abs >= 10 ? abs.toFixed(1) : abs.toFixed(2)
  return points > 0 ? `${text} worse` : `${text} better`
}

/** Text colour for slippage: red when worse than planned, green when better. */
export function slippageTone(points: number | null): string {
  if (points === null || points === 0) return 'text-slate-300'
  return points > 0 ? 'text-rose-300' : 'text-emerald-300'
}

/**
 * The share of the previous step that reached this one, or null for the first step or an empty
 * previous step.
 *
 * @param steps the funnel steps in order
 * @param index the step to measure
 */
export function keptFromPrevious(steps: FunnelStep[], index: number): number | null {
  if (index === 0) return null
  const previous = steps[index - 1].total
  return previous === 0 ? null : (steps[index].total / previous) * 100
}

/**
 * The step after which the most is lost, in share of the previous step: where to look first.
 * Needs at least 5 at the previous step, so one or two ideas don't point the wrong way.
 *
 * @param steps the funnel steps in order
 */
export function biggestDrop(steps: FunnelStep[]): FunnelStep | null {
  let worst: FunnelStep | null = null
  let worstKept = 101
  steps.forEach((step, i) => {
    const kept = keptFromPrevious(steps, i)
    if (kept !== null && steps[i - 1].total >= 5 && kept < worstKept) {
      worstKept = kept
      worst = step
    }
  })
  return worst
}
