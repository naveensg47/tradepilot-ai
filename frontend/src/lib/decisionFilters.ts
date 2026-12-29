import type { DecisionSummary } from '../api/insightsTypes'
import type { Trade } from '../api/autopilotTypes'

/**
 * Filters and plain groupings for AI Insights (R18, U06). Pure functions, so they are easy to test.
 */

/**
 * Why a read ended without a trade, in three groups the trader can tell apart (U06: a technical
 * failure must never look like the AI choosing not to trade).
 *
 * - TECHNICAL: something broke or was missing (AI unreachable, too little data, a late candle).
 * - AI_SAID_NO: the AI looked and did not like the trade.
 * - RULE: a safety or market rule in code stopped it (chaotic market, too little reward, size).
 */
export type NoTradeKind = 'TECHNICAL' | 'AI_SAID_NO' | 'RULE'

/** Skip reasons that mean something went wrong, not a judgement. */
const TECHNICAL = new Set([
  'AI_UNAVAILABLE',
  'INSUFFICIENT_HISTORY',
  'INSTRUMENT_UNAVAILABLE',
  'LATE_CLOSE',
  'STALE_DECISION',
])

/** Skip reasons that are the AI's own judgement. */
const AI_SAID_NO = new Set(['NO_SETUP', 'LOW_CONVICTION', 'REASON_GONE'])

/** Plain names of the three groups, for filters and the detail banner. */
export const NO_TRADE_KIND_LABEL: Readonly<Record<NoTradeKind, string>> = {
  TECHNICAL: 'Technical problem',
  AI_SAID_NO: 'AI chose not to trade',
  RULE: 'Stopped by a safety or market rule',
}

/** One sentence per group for the decision detail. */
export const NO_TRADE_KIND_TEXT: Readonly<Record<NoTradeKind, string>> = {
  TECHNICAL:
    'No trade because something did not work (for example the AI could not be reached or data was missing). This is not the AI saying no.',
  AI_SAID_NO: 'The AI looked at the market and did not like the trade.',
  RULE: 'A rule in the app stopped this trade, whatever the AI thought (for example too little reward for the risk, or a wild market).',
}

/**
 * The group of a skipped read, or null for a trade.
 *
 * @param skipReason the stored skip reason, or null
 */
export function noTradeKind(skipReason: string | null | undefined): NoTradeKind | null {
  if (!skipReason) return null
  if (TECHNICAL.has(skipReason)) return 'TECHNICAL'
  if (AI_SAID_NO.has(skipReason)) return 'AI_SAID_NO'
  return 'RULE'
}

/** Which way a read pointed, for the side filter. */
export type SideFilter = '' | 'LONG' | 'SHORT'

/** Filters the trader picked on AI Insights; empty strings mean "any". */
export interface InsightFilters {
  side: SideFilter
  timeframe: string
  kind: '' | NoTradeKind
  reason: string
}

/** No filter at all. */
export const NO_FILTERS: InsightFilters = { side: '', timeframe: '', kind: '', reason: '' }

/**
 * Keeps the reads that match every chosen filter.
 *
 * @param list reads
 * @param f the filters
 */
export function filterDecisions(
  list: readonly DecisionSummary[],
  f: InsightFilters,
): DecisionSummary[] {
  return list.filter(
    (d) =>
      (!f.side || d.direction === f.side) &&
      (!f.timeframe || d.timeframe === f.timeframe) &&
      (!f.kind || noTradeKind(d.skipReason) === f.kind) &&
      (!f.reason || d.skipReason === f.reason),
  )
}

/**
 * The distinct values of one field in a list, sorted, for building a filter's options from what is
 * actually loaded.
 *
 * @param list reads
 * @param pick the field
 */
export function distinct(
  list: readonly DecisionSummary[],
  pick: (d: DecisionSummary) => string | null | undefined,
): string[] {
  return [...new Set(list.map(pick).filter((v): v is string => !!v))].sort()
}

/** What the trader's own account did with a read (U06 "account verdict"). */
export type AccountVerdict =
  { kind: 'TRADED'; trade: Trade } | { kind: 'NOT_TRADED' } | { kind: 'UNKNOWN' }

/**
 * Finds the account's trade from a read among the recent trades.
 *
 * @param decisionId the read
 * @param trades recent trades, or undefined when they could not be loaded
 * @param complete whether the list surely reaches back past the read (otherwise a missing trade is
 *     "not known", never "not traded")
 */
export function accountVerdict(
  decisionId: number,
  trades: readonly Trade[] | undefined,
  complete: boolean,
): AccountVerdict {
  if (!trades) return { kind: 'UNKNOWN' }
  const trade = trades.find((t) => t.decisionId === decisionId)
  if (trade) return { kind: 'TRADED', trade }
  return complete ? { kind: 'NOT_TRADED' } : { kind: 'UNKNOWN' }
}
