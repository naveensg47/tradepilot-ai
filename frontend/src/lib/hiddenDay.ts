import type {
  PastDayGame,
  PastDayMarket,
  PastDayOrder,
  PastDayResult,
  PastDayTrade,
} from '../api/pastDayTypes'
import type { TradeType } from '../api/autopilotTypes'
import type { Bar } from './candles'
import { seconds } from './dayReplay'

/**
 * "You against the AI" (ADR-0203): the user's orders on a hidden past day. Pure functions. The
 * server answers with whole trades, ends included, so what may be shown is decided by lib/pastDay.
 */

/** Charts of a hidden day show this date (1 January 2001), so the axis does not name the real one. */
const NEUTRAL_DAY = Date.UTC(2001, 0, 1) / 1000
const DAY_SECONDS = 86_400

/** Stop distance offered for each kind of trade, in usual 5 minute candles. */
const STOP_CANDLES: Record<TradeType, number> = { SCALP: 2, INTRADAY: 4, SWING: 10 }

/** Days below which a score is mostly luck. */
export const ENOUGH_DAYS = 20

/** Kinds of trade an account can choose from; on Delta a trade simply runs to its stop or target. */
export function typesOf(account: PastDayMarket['account']): readonly TradeType[] {
  return account === 'ZERODHA' ? ['SCALP', 'INTRADAY', 'SWING'] : ['INTRADAY']
}

/** Whole days to add so a day is drawn as the neutral one; the time of day stays. */
export function neutralShift(opens: number): number {
  return Math.floor((NEUTRAL_DAY - opens) / DAY_SECONDS) * DAY_SECONDS
}

/** Stop and target distances to start from, sized by how much the price has moved lately. */
export function usualPoints(
  bars: readonly Bar[],
  type: TradeType,
): { stop: number; target: number } | null {
  const last = bars.slice(-20)
  if (last.length === 0) return null
  const range = last.reduce((sum, b) => sum + b.high - b.low, 0) / last.length
  const stop = nice(range * STOP_CANDLES[type])
  return { stop, target: nice(stop * 2) }
}

/** Rounds to two digits that matter, so the offer reads like a person's number. */
function nice(value: number): number {
  return value > 0 ? Number(value.toPrecision(2)) : 1
}

/** An order at the clock's minute, with its distances turned into prices. */
export function orderAt(
  clock: number,
  price: number,
  type: TradeType,
  side: 'BUY' | 'SELL',
  points: { stop: number; target: number },
): PastDayOrder {
  const way = side === 'BUY' ? 1 : -1
  return {
    at: minuteOf(clock),
    type,
    side,
    stop: round(price - way * points.stop),
    target: round(price + way * points.target),
    closeAt: null,
  }
}

function round(price: number): number {
  return Math.round(price * 100) / 100
}

/** The started minute of the day's clock, as the server wants it. */
export function minuteOf(clock: number): string {
  return new Date(Math.floor(clock / 60) * 60_000).toISOString()
}

/** The user's trades that run at a moment. */
export function runningOwn(result: PastDayResult | null, clock: number): PastDayTrade[] {
  return (result?.trades ?? []).filter(
    (t) => seconds(t.openedAt) <= clock && (t.closedAt == null || seconds(t.closedAt) > clock),
  )
}

/** Trades placed but not open yet: an order takes a moment to go in. */
export function goingIn(result: PastDayResult | null, clock: number): PastDayTrade[] {
  return (result?.trades ?? []).filter((t) => seconds(t.openedAt) > clock)
}

/** The orders with one trade closed by hand at a moment. */
export function closedByHand(
  orders: readonly PastDayOrder[],
  trade: PastDayTrade,
  clock: number,
): PastDayOrder[] {
  const mine = orders.findLastIndex(
    (o) =>
      o.type === trade.type &&
      o.side === trade.side &&
      seconds(o.at) <= seconds(trade.openedAt) &&
      o.closeAt == null,
  )
  return orders.map((o, i) => (i === mine ? { ...o, closeAt: minuteOf(clock) } : o))
}

/** Days on which the user made more than the strategies and than the AI. */
export function gameTally(games: readonly PastDayGame[]) {
  const withAi = games.filter((g) => g.ai != null)
  return {
    days: games.length,
    beatRules: games.filter((g) => g.own.money > g.rules.money).length,
    aiDays: withAi.length,
    beatAi: withAi.filter((g) => g.own.money > g.ai!.money).length,
  }
}
