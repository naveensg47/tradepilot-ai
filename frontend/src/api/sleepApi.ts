import { getAuthJson, requestJson } from './http'
import type { SleepMode } from './sleepTypes'

const SLEEP_API = '/api/v1/sleep-mode'

/** Sleep mode now, the schedule and the away time (ADR-0052). */
export function fetchSleepMode(): Promise<SleepMode> {
  return getAuthJson<SleepMode>(SLEEP_API)
}

/**
 * Sets the daily schedule. Switching it on during its hours starts sleep mode at once; switching
 * it off does not end a sleep in progress.
 *
 * @param schedule on or off, and the local start and end times ("23:30", "07:00")
 */
export function saveSleepSchedule(schedule: {
  enabled: boolean
  start: string
  end: string
}): Promise<SleepMode> {
  return requestJson<SleepMode>(`${SLEEP_API}/schedule`, {
    method: 'PUT',
    auth: true,
    body: schedule,
  })
}

/**
 * "I'm away until": sleep mode from now until then. Null clears it for next time; a sleep in
 * progress keeps its end.
 *
 * @param until ISO-8601 time, or null
 */
export function setAwayUntil(until: string | null): Promise<SleepMode> {
  return requestJson<SleepMode>(`${SLEEP_API}/away`, { method: 'PUT', auth: true, body: { until } })
}
