import type { CalendarEvent, ImpactLevel, MarketImpact, PastRelease } from '../api/autopilotTypes'
import { formatNumber } from './format'

/** Short name and colour of each level of past effect. */
export const LEVEL_BADGE: Readonly<Record<ImpactLevel, { label: string; className: string }>> = {
  BIG: { label: 'Big mover', className: 'bg-rose-500/15 text-rose-200' },
  SOME: { label: 'Short jump', className: 'bg-amber-500/15 text-amber-200' },
  LITTLE: { label: 'Little effect', className: 'bg-slate-800 text-slate-300' },
}

/** Releases of one kind on one day, shown as one row. */
export interface NewsGroup {
  key: string
  /** The measured kind, or null when this news has no known past. */
  kind: string | null
  time: string
  /** The calendar's own titles, without the country in front. */
  titles: string[]
  /** True when the autopilot opens no new trades around it. */
  pauses: boolean
}

/**
 * Puts titles that are one piece of news into one row: "CPI m/m" and "Core CPI m/m" come out in the
 * same minute, and the Fed's rate, statement and press conference within half an hour.
 *
 * @param events the calendar, in any order
 * @param now current time in milliseconds; what is already out is left out
 * @returns the coming news, soonest first
 */
export function groupNews(events: readonly CalendarEvent[], now: number): NewsGroup[] {
  const groups = new Map<string, NewsGroup>()
  const coming = events
    .filter((e) => Date.parse(e.eventTime) > now)
    .sort((a, b) => Date.parse(a.eventTime) - Date.parse(b.eventTime))
  for (const e of coming) {
    const key = e.kind ? `${e.kind} ${e.eventTime.slice(0, 10)}` : `${e.title} ${e.eventTime}`
    const title = e.title.replace(/^US /, '')
    const group = groups.get(key)
    if (group) {
      group.titles.push(title)
      group.pauses ||= e.impact === 'HIGH'
    } else {
      groups.set(key, {
        key,
        kind: e.kind ?? null,
        time: e.eventTime,
        titles: [title],
        pauses: e.impact === 'HIGH',
      })
    }
  }
  return [...groups.values()]
}

/**
 * A past move in points at today's price, because a percent of three years of prices compares and a
 * number of points of three years ago does not.
 *
 * @param pct move in percent
 * @param price price now, or null when unknown
 * @returns for example "523 points", "19.2 points", or "0.53%" without a price
 */
export function moveText(pct: number, price: number | null): string {
  if (price === null) {
    return `${formatNumber(Math.abs(pct))}%`
  }
  const points = (Math.abs(pct) / 100) * price
  return `${formatNumber(points, points >= 100 ? 0 : 1)} points`
}

/**
 * How many times wider than an ordinary hour, for example "2.4 times a normal hour".
 *
 * @param m the market's past
 */
export function timesNormal(m: MarketImpact): string {
  const times = m.hour / m.normalHour
  return times < 1.15 ? 'About a normal hour' : `${formatNumber(times, 1)} times a normal hour`
}

/** One past release with its move per market. */
export interface ReleaseRow {
  time: string
  moves: Record<string, PastRelease>
}

/**
 * One row per release, with the markets side by side.
 *
 * @param releases one entry per release and market
 * @returns newest first
 */
export function releaseRows(releases: readonly PastRelease[]): ReleaseRow[] {
  const rows = new Map<string, ReleaseRow>()
  for (const r of releases) {
    const row = rows.get(r.time) ?? { time: r.time, moves: {} }
    row.moves[r.symbol] = r
    rows.set(r.time, row)
  }
  return [...rows.values()].sort((a, b) => Date.parse(b.time) - Date.parse(a.time))
}
