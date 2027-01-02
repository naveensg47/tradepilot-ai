import type { PastDayMarket, Practice, PracticeRound } from '../api/pastDayTypes'

/** The morning practice (ADR-0205). Pure functions. */

/** Key of an account's practice. */
export function practiceKey(account: PastDayMarket['account']) {
  return ['past-day', 'practice', account] as const
}

/** Address of today's round. */
export function practicePath(account: PastDayMarket['account']): string {
  return `${account === 'ZERODHA' ? '/zerodha' : ''}/past-day?practice`
}

/** Days shown on the card. */
const SHOWN_DAYS = 7

/** One day of the last week on the card. */
export interface PracticeDay {
  on: string
  /** For example "Mon". */
  name: string
  /** 1 to 3, or null without a finished round. */
  stars: number | null
}

/** Today's round, started or not. */
export function todaysRound(p: Practice): PracticeRound | undefined {
  return p.rounds.find((r) => r.on === p.today)
}

/** The last seven days, today last. */
export function lastDays(p: Practice): PracticeDay[] {
  return Array.from({ length: SHOWN_DAYS }, (_, i) => {
    const at = new Date(`${p.today}T00:00:00Z`)
    at.setUTCDate(at.getUTCDate() - (SHOWN_DAYS - 1 - i))
    const on = at.toISOString().slice(0, 10)
    return {
      on,
      name: at.toLocaleDateString('en-GB', { weekday: 'short', timeZone: 'UTC' }),
      stars: p.rounds.find((r) => r.on === on)?.stars ?? null,
    }
  })
}

/** The row of days in words. */
export function streakText(p: Practice): string {
  if (p.streak === 0) {
    return p.best > 0 ? `Your best is ${days(p.best)} in a row.` : 'Start a row of days today.'
  }
  const row = `${days(p.streak)} in a row`
  return p.best > p.streak ? `${row}, your best is ${p.best}.` : `${row}, your best so far.`
}

function days(count: number): string {
  return `${count} ${count === 1 ? 'day' : 'days'}`
}

/** Filled and empty stars, for example "★★☆". */
export function starsText(stars: number): string {
  return '★'.repeat(stars) + '☆'.repeat(3 - stars)
}
