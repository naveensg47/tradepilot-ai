import type { Verdict } from '../api/researchTypes'
import type {
  LeagueLevel,
  LeagueRow,
  StrategyFinding,
  StrategyLeague,
  StrategySlice,
  WorkshopMarket,
} from '../api/workshopTypes'
import { formatDay } from './format'
import { TRADE_TYPE_LABELS } from './tradeTypes'

/** Wording of the strategy tools every account shares (ADR-0201). Pure functions. */

/** A share of the money at risk as a percentage with a sign, for example "+8.3%". */
export function shareOfRisk(value: number): string {
  const pct = Math.round(value * 1000) / 10
  return `${pct < 0 ? '−' : pct > 0 ? '+' : ''}${Math.abs(pct).toFixed(1)}%`
}

/** "10 of 18 won", or that there was no trade. */
export function wonSlice(s: StrategySlice): string {
  return s.trades ? `${s.won} of ${s.trades} won` : 'No trade yet'
}

/** Whole money in the account's currency, for example "₹2,05,000" or "$10,100". */
export function wholeMoney(value: number, currency: 'INR' | 'USD'): string {
  return new Intl.NumberFormat(currency === 'INR' ? 'en-IN' : 'en-US', {
    style: 'currency',
    currency,
    maximumFractionDigits: 0,
  }).format(Math.round(value) || 0)
}

/** Shown name of a market. */
export function marketName(markets: readonly WorkshopMarket[], key: string): string {
  return markets.find((m) => m.key === key)?.name ?? key
}

/** Plain names of the checks. */
export const WORKSHOP_CHECKS: Readonly<Record<string, string>> = {
  ENOUGH_TRADES: 'Enough trades to judge',
  UNSEEN_PROFIT: 'Made money on newer prices',
  STEADY_PARTS: 'Steady over time',
  SURVIVES_HIGHER_COSTS: 'Still pays with higher costs',
  BEATS_LUCK: 'Better than luck',
}

/** What to read before using a strategy, as short facts. */
export function findingFacts(f: StrategyFinding): string[] {
  const missing = f.checks.filter((c) => !c.passed)
  return [
    `On newer prices, from ${formatDay(f.split)} to ${formatDay(f.to)}: ${wonSlice(f.unseen)}, ${shareOfRisk(f.unseen.average)} of the money at risk per trade after costs.`,
    `Worst losing stretch there: ${f.unseen.worstDip.toFixed(1)} times the money at risk on one trade.`,
    missing.length === 0
      ? 'It passed every check.'
      : `Not passed: ${missing.map((c) => (WORKSHOP_CHECKS[c.code] ?? c.code).toLowerCase()).join(', ')}.`,
  ]
}

/** Finds of one market and trade type, by verdict. */
export function findsBy(
  findings: readonly StrategyFinding[],
  market: string,
  type: string,
  verdict: Verdict,
): StrategyFinding[] {
  return findings.filter(
    (f) => f.card.market === market && f.card.type === type && f.verdict === verdict,
  )
}

/** Names of the levels. */
export const LEVEL_LABELS: Readonly<Record<LeagueLevel, string>> = {
  PROVEN: 'Proven',
  AHEAD: 'Ahead, can still be luck',
  STARTING: 'Too early to say',
  BEHIND: 'No profit after enough trades',
  OUT: 'Left the league',
}

/** One sentence that sums the league up, without praising anyone early. */
export function leagueNews(league: StrategyLeague): string {
  const playing = league.rows.filter((r) => r.level !== 'OUT').length
  if (playing === 0) return 'Nobody plays yet. Strategies join by themselves.'
  const proven = league.rows.filter((r) => r.level === 'PROVEN')
  const ahead = league.rows.filter((r) => r.level === 'AHEAD').length
  const count = `${playing} ${playing === 1 ? 'strategy plays' : 'strategies play'}.`
  if (proven.length) {
    return `${count} Proven so far: ${proven.map((r) => r.card.name).join(', ')}.`
  }
  if (ahead) {
    return `${count} ${ahead} ${ahead === 1 ? 'is' : 'are'} in profit after enough trades, but none has beaten luck yet.`
  }
  return league.rows.some((r) => r.level === 'BEHIND')
    ? `${count} None is in profit after enough trades.`
    : `${count} None has enough trades yet to say anything.`
}

/** What the luck check says about a member. */
export function luckLine(row: LeagueRow, league: StrategyLeague): string {
  if (row.result.trades < league.enoughTrades) {
    return `${league.enoughTrades - row.result.trades} more trades before its result counts.`
  }
  if (row.level === 'BEHIND') {
    return 'It made no profit after enough trades. It stays here only because it is in use.'
  }
  if (row.luckPct == null) return 'Its trades are on too few weeks to tell it from luck.'
  return `By luck alone, the best of all members would look this good ${Math.round(row.luckPct)}% of the time. It is proven at ${league.maxLuckPct}% or less.`
}

/** What a league result says before using the strategy. */
export function leagueFacts(row: LeagueRow, league: StrategyLeague): string[] {
  const type = TRADE_TYPE_LABELS[row.card.type].toLowerCase()
  return [
    row.result.trades
      ? `In the league since ${formatDay(row.joinedAt)}: ${wonSlice(row.result)}, ${shareOfRisk(row.result.average)} of the money at risk per trade.`
      : `In the league since ${formatDay(row.joinedAt)}, with no finished trade yet.`,
    luckLine(row, league),
    `It opens the next ${type} trades on paper.`,
  ]
}
