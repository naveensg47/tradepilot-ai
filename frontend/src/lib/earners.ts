import type { CalendarEvent } from '../api/autopilotTypes'
import type { MultiDayMarket } from '../api/multiDayTypes'
import type { StrategyRecord } from '../api/researchTypes'

/** Names of the two rules that made money in every long test, as the backend names their trades. */
export const TREND_RULE = '5-day breakout'
export const NEWS_RULE = 'News first move'

/** News the gold rule trades, in everyday words (ADR-0168); the Fed's press conference was not tested. */
const NEWS_KINDS: ReadonlyMap<string, string> = new Map([
  ['FOMC', 'US interest rates'],
  ['CPI', 'US inflation'],
  ['JOBS', 'US jobs report'],
])

/** What a strategy's closed trades came to, over all trade types. */
export interface Earner {
  name: string
  symbol: string
  source: StrategyRecord['source']
  trades: number
  wins: number
  pnl: number
}

/** Adds up records of the same strategy on the same market. */
function perMarket(records: readonly StrategyRecord[]): Earner[] {
  const sums = new Map<string, Earner>()
  for (const r of records) {
    const key = `${r.source}|${r.name}|${r.symbol}`
    const sum = sums.get(key)
    if (sum) {
      sum.trades += r.trades
      sum.wins += r.wins
      sum.pnl += r.pnl
    } else {
      const { name, symbol, source, trades, wins, pnl } = r
      sums.set(key, { name, symbol, source, trades, wins, pnl })
    }
  }
  return [...sums.values()]
}

/**
 * One rule's own closed trades on all markets together.
 *
 * @param records the account's records
 * @param name the rule, {@link TREND_RULE} or {@link NEWS_RULE}
 */
export function ruleRecord(records: readonly StrategyRecord[], name: string) {
  return records
    .filter((r) => r.source === 'FIXED_RULE' && r.name === name)
    .reduce(
      (sum, r) => ({
        trades: sum.trades + r.trades,
        wins: sum.wins + r.wins,
        pnl: sum.pnl + r.pnl,
      }),
      { trades: 0, wins: 0, pnl: 0 },
    )
}

/**
 * The other strategies that are up after fees, most money first. The two rules are left out: they
 * have their own lines.
 *
 * @param records the account's records
 * @param most how many to return
 */
export function topEarners(records: readonly StrategyRecord[], most: number): Earner[] {
  return perMarket(records)
    .filter((e) => e.pnl >= 0.005 && e.name !== TREND_RULE && e.name !== NEWS_RULE)
    .toSorted((a, b) => b.pnl - a.pnl)
    .slice(0, most)
}

/** The start price of a trend trade that is closest to the price now. */
export interface NextStart {
  buy: boolean
  price: number
  /** How far the price still has to go, in percent; 0 when it is already there. */
  awayPct: number
}

/**
 * Which start price of a market is nearer.
 *
 * @param market what the market waits for
 * @param price the price now, or null when unknown
 */
export function nextStart(market: MultiDayMarket, price: number | null): NextStart | null {
  if (!price || market.buyAbove === null || market.sellBelow === null) return null
  const up = Math.max(0, (100 * (market.buyAbove - price)) / price)
  const down = Math.max(0, (100 * (price - market.sellBelow)) / price)
  return up <= down
    ? { buy: true, price: market.buyAbove, awayPct: up }
    : { buy: false, price: market.sellBelow, awayPct: down }
}

/**
 * The next release the gold news rule may trade, with its everyday name.
 *
 * @param events coming news
 * @param now the time now
 */
export function nextTradedNews(events: readonly CalendarEvent[], now: number) {
  const next = events
    .filter(
      (e) =>
        e.kind != null &&
        NEWS_KINDS.has(e.kind) &&
        !/press conference/i.test(e.title) &&
        Date.parse(e.eventTime) > now,
    )
    .toSorted((a, b) => Date.parse(a.eventTime) - Date.parse(b.eventTime))[0]
  return next && { at: next.eventTime, label: NEWS_KINDS.get(next.kind ?? '') ?? next.title }
}
