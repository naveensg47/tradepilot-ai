import type { Trade } from '../api/autopilotTypes'

/**
 * Money and points the way the whole app shows them (ADR-0042): dollars with a sign and two
 * decimals, points with a sign, and one colour rule (green up, red down, grey flat). Pure
 * functions, so every page formats the same number the same way.
 */

/** Text colour class for an amount: green when up, red when down, grey when zero or unknown. */
export function moneyTone(value: number | null | undefined): string {
  if (value == null || !Number.isFinite(value) || Math.abs(value) < 0.005) return 'text-slate-300'
  return value > 0 ? 'text-emerald-300' : 'text-rose-300'
}

/**
 * Dollars with a sign: "+$46.20", "−$12.00", "$0.00"; "–" when unknown.
 *
 * @param value amount in USD
 */
export function formatSignedUsd(value: number | null | undefined): string {
  if (value == null || !Number.isFinite(value)) return '–'
  const abs = new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: 'USD',
  }).format(Math.abs(value))
  if (Math.abs(value) < 0.005) return abs
  return `${value > 0 ? '+' : '−'}${abs}`
}

/** Profit or loss of an open trade right now. */
export interface LivePnl {
  /** Points in the trade's favour (negative when against it). */
  points: number
  /** Dollars before fees, or null when the contract size is unknown. */
  usd: number | null
}

/**
 * Profit or loss of an open trade at the live price, before fees: points in its favour, and
 * dollars when the contract size is known (points × filled contracts × contract value).
 * Null for a trade that is not open or has no live price.
 *
 * @param trade the trade
 * @param price live price of its market
 * @param contractValue size of one contract in the base asset, for example "0.001" BTC
 */
export function livePnl(
  trade: Trade,
  price: number | null | undefined,
  contractValue: string | null | undefined,
): LivePnl | null {
  const entry = Number(trade.entryPrice)
  if (trade.status !== 'OPEN' || price == null || !Number.isFinite(price) || !trade.entryPrice) {
    return null
  }
  const points = trade.direction === 'SHORT' ? entry - price : price - entry
  const size = Number(contractValue)
  const contracts = trade.plan?.openContracts ?? trade.filledContracts
  return {
    points,
    usd: Number.isFinite(size) && size > 0 ? points * contracts * size : null,
  }
}

/** Totals of finished trades: how many, won, lost, money after fees and fees paid. */
export interface ClosedSummary {
  count: number
  wins: number
  losses: number
  net: number
  fees: number
}

/**
 * Adds up the closed trades in a list: money after fees, fees, and how many won or lost.
 *
 * @param trades trades in any status; only closed ones with a result count
 */
export function closedSummary(trades: readonly Trade[]): ClosedSummary {
  const closed = trades.filter(
    (t) => t.status === 'CLOSED' && Number.isFinite(Number(t.pnl ?? NaN)),
  )
  const pnl = closed.map((t) => Number(t.pnl))
  const fee = (t: Trade) => (Number.isFinite(Number(t.fees ?? NaN)) ? Number(t.fees) : 0)
  return {
    count: closed.length,
    wins: pnl.filter((p) => p > 0).length,
    losses: pnl.filter((p) => p < 0).length,
    net: pnl.reduce((a, b) => a + b, 0),
    fees: closed.reduce((a, t) => a + fee(t), 0),
  }
}

/**
 * Points a finished trade made: exit minus entry, in the trade's favour. Null without both prices.
 *
 * @param trade a closed trade
 */
export function closedPoints(trade: Trade): number | null {
  const entry = Number(trade.entryPrice ?? NaN)
  const exit = Number(trade.exitPrice ?? NaN)
  if (!Number.isFinite(entry) || !Number.isFinite(exit)) return null
  return trade.direction === 'SHORT' ? entry - exit : exit - entry
}

/**
 * The share of placed trades that made money after fees, for example "53%", or "–" without any.
 * Every page that shows a win rate uses this one and {@link wonCount}, so they cannot differ in
 * what they count or how they round (ADR-0164).
 *
 * @param r closed trades and how many of them made money
 */
export function wonShare(r: { count: number; wins: number }): string {
  return r.count > 0 ? `${Math.round((r.wins / r.count) * 100)}%` : '–'
}

/**
 * The count behind {@link wonShare}, for example "9 of 17 trades"; never shown apart from it.
 *
 * @param r closed trades and how many of them made money
 */
export function wonCount(r: { count: number; wins: number }): string {
  return r.count > 0
    ? `${r.wins} of ${r.count} trade${r.count === 1 ? '' : 's'}`
    : 'none closed yet'
}
