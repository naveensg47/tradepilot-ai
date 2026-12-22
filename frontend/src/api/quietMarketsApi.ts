import { getAuthJson, requestJson } from './http'
import type { QuietMarkets, WeekendPause } from './quietMarketsTypes'

const QUIET_API = '/api/v1/autopilot/quiet-markets'
const WEEKEND_API = '/api/v1/autopilot/weekend-pause'

/** The holiday guard, weekend prep and scalp-to-swing switches, with the dates ahead. */
export function fetchQuietMarkets(): Promise<QuietMarkets> {
  return getAuthJson<QuietMarkets>(QUIET_API)
}

/**
 * Changes one or more switches at once; a missing one keeps its value.
 *
 * @param change the switches to change
 */
export function changeQuietMarkets(
  change: Partial<Pick<QuietMarkets, 'holidayMode' | 'weekendPrep' | 'scalpToSwing'>>,
): Promise<QuietMarkets> {
  return requestJson<QuietMarkets>(QUIET_API, { method: 'PUT', auth: true, body: change })
}

/** Whether new trades pause at the weekend (ADR-0048). */
export function fetchWeekendPause(): Promise<WeekendPause> {
  return getAuthJson<WeekendPause>(WEEKEND_API)
}

/**
 * Switches the weekend pause on or off.
 *
 * @param enabled true for no new trades at the weekend
 */
export function setWeekendPause(enabled: boolean): Promise<WeekendPause> {
  return requestJson<WeekendPause>(WEEKEND_API, { method: 'PUT', auth: true, body: { enabled } })
}
