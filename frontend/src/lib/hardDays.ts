import type { HardDays, PastDayTrade } from '../api/pastDayTypes'
import { seconds } from './dayReplay'
import { dayLabel } from './pastDay'

/**
 * The worst-day test (ADR-0204): what a hard day would have done to the account. Pure functions.
 */

/** What a day did to the account. */
export interface DayDamage {
  /** Result after costs in the market's currency; only trades the daily limit let through. */
  money: number
  /** The same in percent of the account; null when trades have a fixed size. */
  accountPct: number | null
  /** Trades counted. */
  trades: number
  /** When the daily loss limit stopped new trades, in epoch seconds; null when it did not. */
  stoppedAt: number | null
}

/**
 * Adds a day's trades up the way the account would have felt them. Once the closed trades have
 * lost the daily limit, later ones are not opened; those already open still run to their end.
 */
export function dayDamage(
  trades: readonly PastDayTrade[],
  stakes: HardDays['stakes'],
  closes: number,
): DayDamage {
  const pct = (t: PastDayTrade) => (stakes ? (t.money / t.risk) * stakes.riskPct : 0)
  const closedAt = (t: PastDayTrade) => (t.closedAt == null ? Infinity : seconds(t.closedAt))
  const taken: PastDayTrade[] = []
  let stoppedAt: number | null = null
  for (const t of [...trades].sort((a, b) => seconds(a.openedAt) - seconds(b.openedAt))) {
    if (stakes && stoppedAt === null) {
      stoppedAt = limitHit(taken, seconds(t.openedAt))
    }
    if (stoppedAt === null) taken.push(t)
  }
  if (stakes && stoppedAt === null) stoppedAt = limitHit(taken, closes)
  return {
    money: taken.reduce((sum, t) => sum + t.money, 0),
    accountPct: stakes ? taken.reduce((sum, t) => sum + pct(t), 0) : null,
    trades: taken.length,
    stoppedAt,
  }

  /** When the closed trades had lost the daily limit, if that was by a moment. */
  function limitHit(list: readonly PastDayTrade[], by: number): number | null {
    let sum = 0
    for (const t of [...list].sort((a, b) => closedAt(a) - closedAt(b))) {
      if (closedAt(t) > by) break
      sum += pct(t)
      if (stakes && sum <= -stakes.dailyLossPct) return closedAt(t)
    }
    return null
  }
}

/** A change in percent with its sign, for example "−13.0%". */
export function signedPct(value: number): string {
  const text = Math.abs(value).toFixed(1)
  return `${text === '0.0' ? '' : value < 0 ? '−' : '+'}${text}%`
}

/** A day with its year, for example "Mon 23 Mar 2020". */
export function yearLabel(iso: string): string {
  return `${dayLabel(iso)} ${iso.slice(0, 4)}`
}

let last: Promise<unknown> = Promise.resolve()

/** Runs jobs one after the other: each hard day loads months of prices. */
export function inTurn<T>(job: () => Promise<T>): Promise<T> {
  const next = last.then(job)
  last = next.catch(() => undefined)
  return next
}
