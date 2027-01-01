import type { IndexSuggestion } from '../api/indexesTypes'

/** Wording and sums for the Nifty and Sensex page (ADR-0195). */

/** Whole rupees in Indian digit groups, for example "₹17,516". */
export function rupees(value: number): string {
  return `₹${Math.abs(Math.round(value)).toLocaleString('en-IN')}`
}

/** Whole rupees with a sign, for example "+₹34,450" or "−₹17,516". */
export function signedRupees(value: number): string {
  return `${Math.round(value) < 0 ? '−' : '+'}${rupees(value)}`
}

/** Index points with a sign and no decimals, for example "+530" or "−295". */
export function signedIndexPoints(value: number): string {
  const whole = Math.round(value)
  return `${whole < 0 ? '−' : '+'}${Math.abs(whole).toLocaleString('en-US')}`
}

/** An index price without decimals, for example "25,276"; a dash when unknown. */
export function indexPrice(value: number | null): string {
  return value == null ? '–' : Math.round(value).toLocaleString('en-US')
}

/** A trading day such as "4 Jan 2027". The day is India's, whatever the viewer's time zone. */
export function tradingDay(iso: string): string {
  return new Date(`${iso}T00:00:00Z`).toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    timeZone: 'UTC',
  })
}

/** Points a running suggestion is ahead (or behind) at a price, before costs. */
export function openPoints(s: IndexSuggestion, last: number | null): number | null {
  if (s.state !== 'RUNNING' || s.entry == null || last == null) {
    return null
  }
  return s.side === 'BUY' ? last - s.entry : s.entry - last
}

/** What the ended suggestions add up to with one futures lot each; null when none has ended. */
export function paperRecord(
  suggestions: IndexSuggestion[],
): { ended: number; won: number; rupees: number } | null {
  const ended = suggestions.filter((s) => s.netPoints != null)
  if (ended.length === 0) {
    return null
  }
  return {
    ended: ended.length,
    won: ended.filter((s) => (s.netPoints ?? 0) > 0).length,
    rupees: ended.reduce((sum, s) => sum + (s.netPoints ?? 0) * s.lotSize, 0),
  }
}
