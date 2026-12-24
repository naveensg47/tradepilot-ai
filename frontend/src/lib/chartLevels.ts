import type { KeyLevel, LevelKind, PriceActionSnapshot, ReadyTrade } from '../api/insightsTypes'
import type { ChartLevel } from './candles'
import { TRADE_TYPE_LABELS } from './tradeTypes'

/**
 * Turns the AI's price-action read and its waiting trades into chart lines. Pure functions, so
 * they are easy to test and cheap for React to call on every render.
 */

/** Plain names of key levels, short enough to fit on the price axis. */
export const LEVEL_LABELS: Readonly<Record<LevelKind, string>> = {
  PREVIOUS_DAY_HIGH: 'Yesterday high',
  PREVIOUS_DAY_LOW: 'Yesterday low',
  TODAY_HIGH: 'Today high',
  TODAY_LOW: 'Today low',
  SWING_HIGH: 'Resistance',
  SWING_LOW: 'Support',
  ROUND_NUMBER: 'Round number',
}

/** What each kind of level means, shown on hover. */
const LEVEL_NOTES: Readonly<Record<LevelKind, string>> = {
  PREVIOUS_DAY_HIGH: "Yesterday's highest price. Sellers often wait here.",
  PREVIOUS_DAY_LOW: "Yesterday's lowest price. Buyers often wait here.",
  TODAY_HIGH: "Today's highest price so far.",
  TODAY_LOW: "Today's lowest price so far.",
  SWING_HIGH: 'A recent top where price turned down. It may stop a rise again.',
  SWING_LOW: 'A recent bottom where price turned up. It may stop a fall again.',
  ROUND_NUMBER: 'A round price that many traders watch.',
}

/** At most this many levels are drawn on each side of the price, nearest first. */
export const LEVELS_PER_SIDE = 3

/**
 * Key levels of the newest read as chart lines: the nearest few above and below the price.
 * Two levels at the same price (yesterday's high that is also a swing high) become one line
 * named after the stronger one, so labels do not sit on top of each other.
 *
 * @param read the newest price-action read, or null/undefined when there is none
 * @param perSide how many levels to keep on each side
 */
export function keyLevelLines(
  read: PriceActionSnapshot | null | undefined,
  perSide = LEVELS_PER_SIDE,
): ChartLevel[] {
  if (!read) {
    return []
  }
  const pick = (levels: readonly KeyLevel[]) =>
    dedupe(levels.filter((l) => Number.isFinite(l.price) && l.price > 0)).slice(0, perSide)
  return [...pick(read.above), ...pick(read.below)].map((l) => ({
    price: l.price,
    title: LEVEL_LABELS[l.kind] ?? 'Level',
    kind: 'key',
    note: LEVEL_NOTES[l.kind],
  }))
}

/** Keeps the first level at each price; the backend lists the most important kind first. */
function dedupe(levels: readonly KeyLevel[]): KeyLevel[] {
  const seen = new Set<number>()
  return levels.filter((l) => {
    if (seen.has(l.price)) {
      return false
    }
    seen.add(l.price)
    return true
  })
}

/**
 * The trigger line of each waiting trade, dashed green for a buy and red for a sell, with the AI's
 * plan and reason as the hover text.
 *
 * @param trades the trades the AI is waiting to enter
 * @param format formats a price for the hover text
 */
export function readyTradeLines(
  trades: readonly ReadyTrade[],
  format: (price: string) => string = (p) => p,
): ChartLevel[] {
  return trades
    .filter((t) => Number(t.triggerPrice) > 0)
    .map((t) => ({
      price: Number(t.triggerPrice),
      title: `${t.direction === 'SHORT' ? 'Sell' : 'Buy'} trigger${
        t.tradeType ? ` (${TRADE_TYPE_LABELS[t.tradeType].toLowerCase()})` : ''
      }`,
      kind: t.direction === 'SHORT' ? 'readyShort' : 'readyLong',
      note: readyTradeNote(t, format),
    }))
}

/**
 * One waiting trade in plain words: "Buy at 3,705 · stop 3,697 · targets 3,715 / 3,723. Reason."
 *
 * @param t the waiting trade
 * @param format formats a price
 */
export function readyTradeNote(
  t: ReadyTrade,
  format: (price: string) => string = (p) => p,
): string {
  const targets = readyTargets(t).map(format).join(' / ')
  const side = t.direction === 'SHORT' ? 'Sell' : 'Buy'
  const type = t.tradeType ? `${TRADE_TYPE_LABELS[t.tradeType]}: ` : ''
  return `${type}${side} at ${format(t.triggerPrice)} · stop ${format(t.stopPrice)} · targets ${targets}. ${
    t.strategy ? `Strategy: ${t.strategy.name}. ` : ''
  }${t.reason}`
}

/**
 * The targets the AI gave, leaving out the "0" placeholders.
 *
 * @param t the waiting trade
 */
export function readyTargets(t: ReadyTrade): string[] {
  return [t.target1, t.target2, t.target3].filter((p) => Number(p) > 0)
}

/**
 * Points from the trigger to the first target, the move the trade needs to pay.
 *
 * @param t the waiting trade
 */
export function readyPoints(t: ReadyTrade): number {
  return Math.abs(Number(t.target1) - Number(t.triggerPrice))
}
