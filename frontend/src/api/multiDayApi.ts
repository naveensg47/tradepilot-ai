import { getAuthJson, requestJson } from './http'
import type { MultiDay } from './multiDayTypes'

const MULTI_DAY_API = '/api/v1/autopilot/multi-day'

/** The multi-day breakouts switch and what each market waits for. */
export function fetchMultiDay(): Promise<MultiDay> {
  return getAuthJson<MultiDay>(MULTI_DAY_API)
}

/**
 * Switches new multi-day trades on or off; a running one keeps its stop and target.
 *
 * @param enabled true to let new ones start
 */
export function setMultiDay(enabled: boolean): Promise<MultiDay> {
  return requestJson<MultiDay>(MULTI_DAY_API, { method: 'PUT', auth: true, body: { enabled } })
}
