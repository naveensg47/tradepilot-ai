import type {
  PastDayChain,
  PastDayChains,
  PastDayOptionLeg,
  PastDayTrade,
} from '../api/pastDayTypes'
import type { Bar } from './candles'
import { seconds } from './dayReplay'
import { indexPrice } from './indexes'
import { endKnown, openedBy } from './pastDay'

/**
 * A past day as a broker's screen shows a live one (ADR-0213): open and closed trades, what each
 * option costs now, and the option chain. Pure functions. As in lib/pastDay, nothing that happened
 * after the clock's time is used before the day is over.
 */

/** One option of a trade at a moment. */
export interface LegNow {
  leg: PastDayOptionLeg
  /** Its price now, or the one it ended at. */
  now: number
  /** Change since the start, in rupees per unit and in percent. */
  change: number
  changePct: number
  /** Dearest and cheapest since the start. */
  high: number
  low: number
  /** Every price since the start, oldest first. */
  prices: number[]
  /** Whether the change helps the trade: a sold option earns when it gets cheaper. */
  helps: boolean | null
}

/** One trade at a moment. */
export interface DayPosition {
  trade: PastDayTrade
  open: boolean
  /** Won or lost so far; null while it cannot be told. */
  money: number | null
  legs: LegNow[]
}

/** A trader's money and trades at a moment. */
export interface DeskTotals {
  total: number
  booked: number
  running: number
  open: number
  closed: number
  won: number
}

/** A price held by a trade, for the mark in the chain. */
export interface HeldOption {
  strike: number
  kind: 'CE' | 'PE'
  side: 'BUY' | 'SELL'
}

/** Number of path points known at a moment. */
function known(minutes: readonly number[], opens: number, clock: number): number {
  const later = minutes.findIndex((m) => opens + m * 60 > clock)
  return later === -1 ? minutes.length : later
}

/** One option of a trade after a number of path points. */
function legNow(leg: PastDayOptionLeg, points: number, ended: boolean): LegNow {
  const prices = leg.prices.slice(0, points)
  const now = ended ? leg.last : (prices.at(-1) ?? leg.entry)
  const seen = [leg.entry, ...prices, now]
  const change = now - leg.entry
  return {
    leg,
    now,
    change,
    changePct: leg.entry > 0 ? (change / leg.entry) * 100 : 0,
    high: Math.max(...seen),
    low: Math.min(...seen),
    prices: [leg.entry, ...prices],
    helps: Math.abs(change) < 0.005 ? null : change > 0 === (leg.side === 'BUY'),
  }
}

/** What a trade in the market itself has won so far, before charges. */
function runningMoney(t: PastDayTrade, bars: readonly Bar[], clock: number): number | null {
  if (t.stop == null || t.stop === t.entry) return null
  // A candle that closed before the trade started says nothing about it.
  const price =
    bars.findLast((b) => b.time + 300 <= clock && b.time + 300 > seconds(t.openedAt))?.close ??
    t.entry
  const points = (price - t.entry) * (t.side === 'BUY' ? 1 : -1)
  return (points / Math.abs(t.entry - t.stop)) * t.risk
}

/**
 * The trades opened by a moment, as they stood then.
 *
 * @param trades all trades of the day
 * @param bars the day's candles
 * @param clock the moment, in seconds
 * @param opens when trading started, in seconds
 * @param closes when it ended, in seconds
 * @returns oldest first
 */
export function positionsAt(
  trades: readonly PastDayTrade[],
  bars: readonly Bar[],
  clock: number,
  opens: number,
  closes: number,
): DayPosition[] {
  return openedBy(trades, clock).map((trade) => {
    const told = endKnown(trade, clock, closes)
    const options = trade.options
    const points = options ? known(options.minutes, opens, clock) : 0
    return {
      trade,
      open: !told || trade.ended === 'OPEN',
      money: told
        ? trade.money
        : options
          ? (options.money[points - 1] ?? 0)
          : runningMoney(trade, bars, clock),
      legs: options ? options.legs.map((leg) => legNow(leg, points, told)) : [],
    }
  })
}

/** Adds positions up. */
export function deskTotals(positions: readonly DayPosition[]): DeskTotals {
  const out: DeskTotals = { total: 0, booked: 0, running: 0, open: 0, closed: 0, won: 0 }
  for (const p of positions) {
    const money = p.money ?? 0
    out.total += money
    if (p.open) {
      out.open += 1
      out.running += money
    } else {
      out.closed += 1
      out.booked += money
      out.won += money > 0 ? 1 : 0
    }
  }
  return out
}

/** An option the way a broker names it, for example "25,100 CE". */
export function optionName(o: { strike: number; kind: 'CE' | 'PE' }): string {
  return `${indexPrice(o.strike)} ${o.kind}`
}

/** One option of the chain at a moment. */
export interface ChainQuote {
  price: number
  /** Change since the day before's close in percent; null when that is unknown. */
  changePct: number | null
}

/** One line of the chain. */
export interface ChainRow {
  strike: number
  call: ChainQuote
  put: ChainQuote
  /** Nearest to the index price. */
  near: boolean
}

/** The chain at a moment. */
export interface ChainNow {
  spot: number
  at: number
  rows: ChainRow[]
}

/** Strikes shown on each side of the index price. */
const EACH_SIDE = 7

/** A price compared with the day before. */
function quote(price: number, before: number | undefined): ChainQuote {
  return { price, changePct: before ? ((price - before) / before) * 100 : null }
}

/**
 * The chain as it stood at a moment, a few strikes around the index price.
 *
 * @param chain one expiry of the day
 * @param clock the moment, in seconds
 * @returns null before the first prices of the day
 */
export function chainAt(chain: PastDayChain, clock: number): ChainNow | null {
  const step = chain.steps.findLast((s) => seconds(s.at) <= clock)
  if (!step) return null
  const near = chain.strikes.reduce(
    (best, k, i) =>
      Math.abs(k - step.spot) < Math.abs(chain.strikes[best]! - step.spot) ? i : best,
    0,
  )
  const first = Math.max(0, near - EACH_SIDE)
  return {
    spot: step.spot,
    at: seconds(step.at),
    rows: chain.strikes.slice(first, near + EACH_SIDE + 1).map((strike, n) => {
      const i = first + n
      return {
        strike,
        call: quote(step.calls[i]!, chain.before?.calls[i]),
        put: quote(step.puts[i]!, chain.before?.puts[i]),
        near: i === near,
      }
    }),
  }
}

/** One option's prices through the day, up to a moment. */
export function optionDay(
  chain: PastDayChain,
  option: { strike: number; kind: 'CE' | 'PE' },
  clock: number,
): number[] {
  const i = chain.strikes.indexOf(option.strike)
  if (i < 0) return []
  return chain.steps
    .filter((s) => seconds(s.at) <= clock)
    .map((s) => (option.kind === 'CE' ? s.calls[i]! : s.puts[i]!))
}

/** The options of the open trades that belong to an expiry. */
export function heldOptions(positions: readonly DayPosition[], expiry: string): HeldOption[] {
  return positions
    .filter((p) => p.open)
    .flatMap((p) => p.legs.map((l) => l.leg))
    .filter((l) => l.expiry === expiry)
    .map(({ strike, kind, side }) => ({ strike, kind, side }))
}

/** The expiry the chain opens with: that of an open trade, or the nearest. */
export function firstChain(
  chains: PastDayChains,
  positions: readonly DayPosition[],
): PastDayChain | undefined {
  return chains.chains.find((c) => heldOptions(positions, c.expiry).length > 0) ?? chains.chains[0]
}
