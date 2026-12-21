import type { Trade, TradeType } from '../api/autopilotTypes'
import { closedSummary, type ClosedSummary } from './money'

/**
 * Trade types (ADR-0114): the AI picks a scalp, an intraday trade or a swing for every trade, each
 * planned on its own chart. These helpers name the types in plain words and split the Trades page
 * and the chart by them.
 */

/** Every type, quickest first. */
export const TRADE_TYPES: readonly TradeType[] = ['SCALP', 'INTRADAY', 'SWING']

/** Short names for badges, chart lines and tabs. */
export const TRADE_TYPE_LABELS: Record<TradeType, string> = {
  SCALP: 'Scalp',
  INTRADAY: 'Intraday',
  SWING: 'Swing',
}

/** One plain line on what each type is, for tooltips and the tab hint. */
export const TRADE_TYPE_HINTS: Record<TradeType, string> = {
  SCALP: 'A quick trade on the 5-minute chart, held minutes to about 2 hours. Tight stop.',
  INTRADAY: 'A trade set up on the 15-minute chart, held a few hours.',
  SWING: 'A trade set up on the 1-hour chart, held up to a day or two. Wider stop, bigger targets.',
}

/** Badge colours per type. */
export const TRADE_TYPE_CLASS: Record<TradeType, string> = {
  SCALP: 'border-amber-500/40 bg-amber-500/15 text-amber-200',
  INTRADAY: 'border-sky-500/40 bg-sky-500/15 text-sky-200',
  SWING: 'border-violet-500/40 bg-violet-500/15 text-violet-200',
}

/**
 * The type of a trade, or null when the server did not say (older servers, unknown candle size).
 *
 * @param trade a trade
 */
export function tradeTypeOf(trade: Pick<Trade, 'tradeType'>): TradeType | null {
  return trade.tradeType ?? null
}

/** A tab on the Trades page: every trade, or one type. */
export type TradeTypeFilter = 'ALL' | TradeType

/**
 * The trades of one tab.
 *
 * @param trades all trades
 * @param filter the tab
 */
export function tradesOfType<T extends Pick<Trade, 'tradeType'>>(
  trades: readonly T[],
  filter: TradeTypeFilter,
): T[] {
  return filter === 'ALL' ? [...trades] : trades.filter((t) => tradeTypeOf(t) === filter)
}

/** Closed results of one type. */
export interface TradeTypeResult {
  type: TradeType
  /** Trades of this type in the list, running or finished. */
  total: number
  summary: ClosedSummary
}

/**
 * Results per type, quickest first, for the "By trade type" strip. Types with no trades at all are
 * still listed, so the trader sees that no swing was taken yet.
 *
 * @param trades trades in any status
 */
export function resultsByType(trades: readonly Trade[]): TradeTypeResult[] {
  return TRADE_TYPES.map((type) => {
    const ofType = tradesOfType(trades, type)
    return { type, total: ofType.length, summary: closedSummary(ofType) }
  })
}
