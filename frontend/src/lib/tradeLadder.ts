import type { Trade } from '../api/autopilotTypes'
import { currentStop, finalTarget, finalTargetName, hasOneTarget } from './trades'

/** A named price on the ladder and how far along it sits, 0 (stop) to 100 (last target). */
export interface LadderStep {
  label: string
  percent: number
}

/** Where a trade stands between its stop and its last target. */
export interface Ladder {
  steps: LadderStep[]
  /** Where the entry sits, kept inside 0 to 100. */
  entry: number
  /** Where the price is now, kept inside 0 to 100; null when there is no fresh price. */
  now: number | null
  /** Whether the price is on the winning side of the entry. */
  winning: boolean
}

/**
 * Places a trade's entry, targets and the live price on one line from the stop to the last target.
 * It works the same for buys and sells: right is always better.
 *
 * @param trade a waiting or open trade
 * @param last the newest price, or null when it is not fresh
 * @returns the ladder, or null when the stop and target do not make a usable range
 */
export function tradeLadder(trade: Trade, last: number | null): Ladder | null {
  const sign = trade.direction === 'LONG' ? 1 : -1
  const stop = Number(currentStop(trade))
  const end = Number(finalTarget(trade))
  const width = (end - stop) * sign
  if (!(stop > 0) || !(end > 0) || !(width > 0)) {
    return null
  }
  const at = (price: number) => (100 * (price - stop) * sign) / width
  const inside = (percent: number) => Math.min(100, Math.max(0, percent))
  const entryPrice = Number(trade.entryPrice ?? trade.plannedEntry)
  const partTargets: LadderStep[] = [
    { label: 'TP1', percent: at(Number(trade.plan?.target1 ?? trade.target1 ?? NaN)) },
    {
      label: 'TP2',
      percent: at(Number((trade.plan ? trade.plan.target2 : trade.target2) ?? NaN)),
    },
  ]
  const steps: LadderStep[] = [
    { label: 'SL', percent: 0 },
    { label: 'Entry', percent: at(entryPrice) },
    ...(hasOneTarget(trade) ? [] : partTargets),
  ]
  return {
    steps: [
      // A stop moved to or past the entry covers it, so the entry is not drawn twice.
      ...steps.filter((s, i) => i === 0 || (s.percent > 0 && s.percent < 100)),
      { label: finalTargetName(trade), percent: 100 },
    ],
    entry: inside(at(entryPrice)),
    now: last === null ? null : inside(at(last)),
    winning: last !== null && (last - entryPrice) * sign >= 0,
  }
}
