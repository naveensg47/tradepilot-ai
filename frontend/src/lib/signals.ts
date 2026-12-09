import type { SignalTimeframe, SignalTimeframes, TargetCheckRow } from '../api/signalsTypes'

/** Everyday names of the signal candle sizes. */
export const TIMEFRAME_LABELS: Readonly<Record<SignalTimeframe, string>> = {
  '15m': '15 minutes',
  '1h': '1 hour',
  '4h': '4 hours',
}

/** Candle size as an adjective, for example "15-minute candles". */
export const TIMEFRAME_ADJECTIVES: Readonly<Record<SignalTimeframe, string>> = {
  '15m': '15-minute',
  '1h': '1-hour',
  '4h': '4-hour',
}

/** What each candle size means for a trader, in one line. */
export const TIMEFRAME_HINTS: Readonly<Record<SignalTimeframe, string>> = {
  '15m': 'Quick trades with small stops. Four times as many AI checks.',
  '1h': 'Medium trades, a few hours long.',
  '4h': 'Calm, longer trades with wide stops. Few AI checks.',
}

/** Shown in place of a number that is not known yet. */
const NONE = '-'

/** Formats US dollars with cents, for example "$4.80". */
export function dollars(value: number): string {
  return `$${value.toFixed(2)}`
}

/**
 * The AI cost of the current choices in one sentence, and whether it can pass the daily budget.
 *
 * @param view the timeframes answer
 */
export function aiCostLine(view: SignalTimeframes): { text: string; overBudget: boolean } {
  const overBudget = view.aiDailyCostEstimate > view.aiDollarsPerDay
  const text =
    `A full day at these settings needs up to ${view.aiCallsNeeded} AI checks, about ` +
    `${dollars(view.aiDailyCostEstimate)} of your ${dollars(view.aiDollarsPerDay)} daily AI budget. ` +
    `Spent today: ${dollars(view.aiSpentToday)}.`
  return { text, overBudget }
}

/** Formats points without needless decimals, for example 240 or 4.7. */
export function points(value: number | null): string {
  if (value == null) {
    return NONE
  }
  return Number.isInteger(value) ? String(value) : value.toFixed(1)
}

/** Formats minutes as "45 min" or "2 h 30 min". */
export function duration(minutes: number | null): string {
  if (minutes == null) {
    return NONE
  }
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  if (h === 0) {
    return `${m} min`
  }
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

/** Signed points, for example "+70.3 points" or "-6 points". */
export function signedPoints(value: number | null): string {
  if (value == null) {
    return NONE
  }
  return `${value > 0 ? '+' : ''}${points(value)} points`
}

/**
 * One row of the target check as a plain sentence.
 *
 * @param row the totals
 * @param target the point target that was checked
 */
export function targetSentence(row: TargetCheckRow, target: number): string {
  if (row.setups === 0) {
    return 'No setups to check yet.'
  }
  return (
    `Reached +${points(target)} before the stop in ${row.hitRatePct}% of ${row.setups} setups. ` +
    `Typical stop ${points(row.medianStopPoints)} points away.`
  )
}

/**
 * The candle size whose setups earned the most per trade at this target, if any earned.
 *
 * @param rows one row per candle size
 */
export function bestRow(rows: TargetCheckRow[]): TargetCheckRow | null {
  return (
    rows
      .filter((r) => r.setups > 0 && (r.averageResultPoints ?? 0) > 0)
      .sort((a, b) => (b.averageResultPoints ?? 0) - (a.averageResultPoints ?? 0))[0] ?? null
  )
}
