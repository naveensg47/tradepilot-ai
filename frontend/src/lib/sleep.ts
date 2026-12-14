/**
 * Pure helpers for Settings › Sleep mode (ADR-0052).
 */

/** Quick "away" choices: label and length in hours. */
export const AWAY_PRESETS: ReadonlyArray<{ label: string; hours: number }> = [
  { label: '2 hours', hours: 2 },
  { label: '8 hours', hours: 8 },
  { label: '1 day', hours: 24 },
  { label: '3 days', hours: 72 },
]

/**
 * A server time "23:30:00" or "23:30" as "23:30", for an <input type="time">.
 *
 * @param value local time from the API
 */
export function hhmm(value: string): string {
  return value.slice(0, 5)
}

/**
 * The time a preset ends, as ISO-8601.
 *
 * @param hours length of the absence
 * @param nowMillis current time, injectable for tests
 */
export function presetUntil(hours: number, nowMillis = Date.now()): string {
  return new Date(nowMillis + hours * 3_600_000).toISOString()
}

/**
 * A value from <input type="datetime-local"> (the browser's local time) as ISO-8601, or null
 * when empty or invalid.
 *
 * @param local for example "2026-12-15T07:00"
 */
export function localInputToIso(local: string): string | null {
  if (!local) return null
  const at = new Date(local)
  return Number.isNaN(at.getTime()) ? null : at.toISOString()
}

/**
 * Whether a schedule runs overnight (its end is earlier than its start), for the wording.
 *
 * @param start "23:30"
 * @param end "07:00"
 */
export function isOvernight(start: string, end: string): boolean {
  return hhmm(end) < hhmm(start)
}
