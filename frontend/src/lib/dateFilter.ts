import type { TimeRange } from '../api/timeRange'
import { formatAge } from './format'

/**
 * Date filters of the lists (ADR-0117). A day is the trader's calendar day in India, the same as in
 * the day replay and the reports, whatever zone the browser is in. Pure functions, easy to test.
 */

/** India has no daylight saving time, so a fixed offset is exact. */
const DAY_OFFSET = '+05:30'
const DAY_ZONE = 'Asia/Kolkata'

/** The ready-made choices; "any" is no filter. */
export type DatePreset = 'any' | 'today' | 'yesterday' | '7d' | '30d'

/** What the trader picked: a ready-made choice, or two days (yyyy-MM-dd), both included. */
export type DateFilter = { preset: DatePreset } | { preset: 'custom'; from: string; to: string }

/** Button texts of the ready-made choices. */
export const DATE_PRESET_LABELS: Readonly<Record<DatePreset, string>> = {
  any: 'Latest',
  today: 'Today',
  yesterday: 'Yesterday',
  '7d': '7 days',
  '30d': '30 days',
}

/**
 * The Indian calendar day of a moment, yyyy-MM-dd.
 *
 * @param millis the moment
 */
export function dayOf(millis: number): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: DAY_ZONE }).format(new Date(millis))
}

/**
 * Moves a day forward or back.
 *
 * @param day yyyy-MM-dd
 * @param days how many days, negative for back
 */
export function addDays(day: string, days: number): string {
  const at = new Date(`${day}T00:00:00Z`)
  at.setUTCDate(at.getUTCDate() + days)
  return at.toISOString().slice(0, 10)
}

/**
 * Whether a text is a real day such as 2026-12-21. Years before 2020 are a half-typed year (the app
 * has no data that old), so they do not count.
 *
 * @param text the text
 */
export function isDay(text: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(text) || text < '2020') return false
  const at = new Date(`${text}T00:00:00Z`)
  return !Number.isNaN(at.getTime()) && at.toISOString().startsWith(text)
}

/**
 * Reads a filter from the page address: a choice such as "yesterday", or "2026-12-20..2026-12-21".
 *
 * @param text the text in the address, or null
 * @param fallback used when the text is missing or makes no sense
 */
export function parseDateFilter(text: string | null, fallback: DatePreset): DateFilter {
  if (text && Object.hasOwn(DATE_PRESET_LABELS, text)) return { preset: text as DatePreset }
  const [from, to, ...rest] = (text ?? '').split('..')
  if (rest.length === 0 && to && isDay(from) && isDay(to) && from <= to) {
    return { preset: 'custom', from, to }
  }
  return { preset: fallback }
}

/**
 * Writes a filter for the page address; the opposite of {@link parseDateFilter}.
 *
 * @param filter the filter
 */
export function dateFilterText(filter: DateFilter): string {
  return filter.preset === 'custom' ? `${filter.from}..${filter.to}` : filter.preset
}

/**
 * The first and last day of a filter, both included, or null for no filter.
 *
 * @param filter the filter
 * @param today today's day, yyyy-MM-dd
 */
export function filterDays(filter: DateFilter, today: string): { from: string; to: string } | null {
  switch (filter.preset) {
    case 'any':
      return null
    case 'today':
      return { from: today, to: today }
    case 'yesterday':
      return { from: addDays(today, -1), to: addDays(today, -1) }
    case '7d':
      return { from: addDays(today, -6), to: today }
    case '30d':
      return { from: addDays(today, -29), to: today }
    case 'custom':
      return { from: filter.from, to: filter.to }
  }
}

/**
 * The moments a filter covers, for the backend: midnight in India at the start of the first day,
 * up to midnight at the end of the last day. Empty for no filter.
 *
 * @param filter the filter
 * @param today today's day, yyyy-MM-dd
 */
export function filterRange(filter: DateFilter, today: string): TimeRange {
  const days = filterDays(filter, today)
  if (!days) return {}
  const midnight = (day: string) => new Date(`${day}T00:00:00${DAY_OFFSET}`).toISOString()
  return { from: midnight(days.from), to: midnight(addDays(days.to, 1)) }
}

/** A day in words, for example "21 Dec 2026". */
function dayText(day: string): string {
  return new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeZone: 'UTC' }).format(
    new Date(`${day}T00:00:00Z`),
  )
}

/**
 * The filter inside a sentence, for example "yesterday" or "from 20 Dec 2026 to 21 Dec 2026".
 * Empty for no filter.
 *
 * @param filter the filter
 */
export function dateFilterPhrase(filter: DateFilter): string {
  switch (filter.preset) {
    case 'any':
      return ''
    case 'today':
    case 'yesterday':
      return filter.preset
    case '7d':
      return 'in the last 7 days'
    case '30d':
      return 'in the last 30 days'
    case 'custom':
      return filter.from === filter.to
        ? `on ${dayText(filter.from)}`
        : `from ${dayText(filter.from)} to ${dayText(filter.to)}`
  }
}

/**
 * When something happened: how long ago within the last 12 hours, else the day and time in India,
 * for example "21 Dec, 14:05", so rows of an older day can be told apart.
 *
 * @param iso ISO-8601 time, or null
 * @param nowMillis current time
 */
export function whenText(iso: string | null, nowMillis: number): string {
  const at = Date.parse(iso ?? '')
  if (Number.isNaN(at) || nowMillis - at < 12 * 3600 * 1000) return formatAge(iso, nowMillis)
  return new Intl.DateTimeFormat('en-GB', {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
    timeZone: DAY_ZONE,
  }).format(new Date(at))
}
