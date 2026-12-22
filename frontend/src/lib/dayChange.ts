import type { Bar } from './candles'

/** Seconds in a day. */
const DAY = 24 * 3600

/**
 * Change over the last 24 hours in percent, from hourly candles that include the live one.
 *
 * @param bars hourly candles, oldest first
 * @returns the change, or null when the candles do not reach back a full day, so a shorter move is
 *     never shown as a day's
 */
export function dayChangePct(bars: readonly Bar[]): number | null {
  const last = bars.at(-1)
  if (!last) {
    return null
  }
  const first = bars.find((b) => b.time >= last.time - DAY)
  if (!first || first.time !== last.time - DAY || !(first.open > 0)) {
    return null
  }
  return 100 * (last.close / first.open - 1)
}
