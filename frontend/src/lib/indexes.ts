import type {
  IndexCandle,
  IndexExitReason,
  IndexLeg,
  IndexState,
  IndexTally,
  IndexTrade,
} from '../api/indexesTypes'
import type { Bar, ChartLevel, ChartMarker } from './candles'
import { TRADE_TYPE_LABELS } from './tradeTypes'
import type { TradeType } from '../api/autopilotTypes'

/** Wording and sums of the Zerodha pages (ADR-0195, ADR-0199). Pure functions. */

/** The indexes followed, most traded first. The keys are the backend's. */
export const INDEX_MARKETS = [
  { key: 'NIFTY50', name: 'Nifty 50' },
  { key: 'SENSEX', name: 'Sensex' },
] as const

/** Shown name of an index. */
export function indexName(key: string): string {
  return INDEX_MARKETS.find((m) => m.key === key)?.name ?? key
}

/** Whole rupees in Indian digit groups, for example "₹17,516". */
export function rupees(value: number): string {
  return `₹${Math.abs(Math.round(value)).toLocaleString('en-IN')}`
}

/** Whole rupees with a sign, for example "+₹34,450" or "−₹17,516"; a dash when unknown. */
export function signedRupees(value: number | null | undefined): string {
  if (value == null) return '–'
  const whole = Math.round(value)
  return `${whole < 0 ? '−' : whole > 0 ? '+' : ''}${rupees(value)}`
}

/** Index points with a sign and no decimals, for example "+530" or "−295". */
export function signedIndexPoints(value: number): string {
  const whole = Math.round(value)
  return `${whole < 0 ? '−' : '+'}${Math.abs(whole).toLocaleString('en-US')}`
}

/** An index price without decimals, for example "25,276"; a dash when unknown. */
export function indexPrice(value: number | null | undefined): string {
  return value == null ? '–' : Math.round(value).toLocaleString('en-US')
}

/** An option price with its paise, for example "₹142.50"; a dash when unknown. */
export function premium(value: number | null | undefined): string {
  return value == null ? '–' : `₹${value.toFixed(2)}`
}

/** A percentage with a sign, for example "+0.42%"; a dash when unknown. */
export function signedPct(value: number | null | undefined): string {
  if (value == null) return '–'
  return `${value < 0 ? '−' : value > 0 ? '+' : ''}${Math.abs(value).toFixed(2)}%`
}

/** A trading day such as "4 Jan 2027". The day is India's, whatever the viewer's time zone. */
export function tradingDay(iso: string): string {
  return new Date(`${iso}T00:00:00Z`).toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    timeZone: 'UTC',
  })
}

/** India's calendar day of a moment, as an ISO date. */
export function indiaDay(millis: number): string {
  return new Date(millis).toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' })
}

/** A price this old while the exchange trades is called late. */
const LATE_MS = 3 * 60_000

/** Minutes the newest price is behind while the exchange trades; null when it is fresh enough. */
export function minutesLate(state: IndexState, now: number): number | null {
  if (!state.open || !state.at) return null
  const age = now - Date.parse(state.at)
  return age > LATE_MS ? Math.floor(age / 60_000) : null
}

/** Trading days in a year, to turn the yearly VIX into one day. */
const DAYS_A_YEAR = 252

/**
 * The move in points that option prices expect of one trading day, from India VIX. About two days
 * in three stay within it.
 */
export function usualDayMove(price: number | null, vix: number | null): number | null {
  return price == null || vix == null ? null : (price * vix) / 100 / Math.sqrt(DAYS_A_YEAR)
}

/** Where the price is against the day's marks. It describes; it does not predict. */
export function dayRead(s: IndexState): { title: string; text: string; tone: 'up' | 'down' | '' } {
  const { last, previousHigh, previousLow, openingHigh, openingLow } = s
  if (last == null || previousHigh == null || previousLow == null) {
    return { title: 'Not enough prices yet', text: 'Waiting for the day’s first prices.', tone: '' }
  }
  if (last > previousHigh) {
    return {
      title: 'Above the previous day’s high',
      text: 'Buyers are stronger than the day before. A fall back below that price would undo it.',
      tone: 'up',
    }
  }
  if (last < previousLow) {
    return {
      title: 'Below the previous day’s low',
      text: 'Sellers are stronger than the day before. A rise back above that price would undo it.',
      tone: 'down',
    }
  }
  if (openingHigh != null && last > openingHigh) {
    return {
      title: 'Above the first 15 minutes',
      text: 'Buyers lead the day, but the previous day’s high is still overhead.',
      tone: 'up',
    }
  }
  if (openingLow != null && last < openingLow) {
    return {
      title: 'Below the first 15 minutes',
      text: 'Sellers lead the day, but the previous day’s low is still below.',
      tone: 'down',
    }
  }
  return {
    title: 'In the middle',
    text: 'Inside the range of the first 15 minutes. Neither side leads.',
    tone: '',
  }
}

/** The day's marks as chart lines. Two marks at the same price become one line. */
export function indexLevels(s: IndexState | undefined): ChartLevel[] {
  if (!s) return []
  const marks: [number | null, string, string][] = [
    [s.previousHigh, 'Previous day high', 'The last trading day’s highest price.'],
    [s.previousLow, 'Previous day low', 'The last trading day’s lowest price.'],
    [s.previousClose, 'Previous close', 'Above it the day is up, below it down.'],
    [s.openingHigh, 'First 15 min high', 'Highest price of the first 15 minutes.'],
    [s.openingLow, 'First 15 min low', 'Lowest price of the first 15 minutes.'],
    [s.dayHigh, 'Day high', 'The day’s highest price so far.'],
    [s.dayLow, 'Day low', 'The day’s lowest price so far.'],
    [s.average50, '50-day average', 'Above it the longer trend is up, below it down.'],
  ]
  const seen = new Set<number>()
  return marks.flatMap(([price, title, note]) => {
    if (price == null || seen.has(Math.round(price))) return []
    seen.add(Math.round(price))
    return [{ price, title, note, kind: 'key' as const }]
  })
}

/** Candles for the chart. The feed has no volume, so it is zero and not drawn. */
export function indexBars(candles: readonly IndexCandle[]): Bar[] {
  return candles.map((c) => ({ ...c, volume: 0 }))
}

/** Entry, stop and target of one trade as chart lines. */
export function tradeLines(t: IndexTrade | undefined): ChartLevel[] {
  if (!t) return []
  const name = TRADE_TYPE_LABELS[t.type].toLowerCase()
  const lines: [number | null, string, ChartLevel['kind']][] = [
    [t.entryIndex, `Entry (${name})`, 'entry'],
    [t.stopIndex, 'Stop-loss', 'stop'],
    [t.targetIndex, 'Target', 'target'],
  ]
  return lines.flatMap(([price, title, kind]) =>
    price == null ? [] : [{ price, title, kind, note: t.reason }],
  )
}

/**
 * Entries and exits as marks on the candles they happened in. Trades before the first candle are
 * left out.
 *
 * @param trades trades of the chart's index
 * @param bars the chart's candles, oldest first
 */
export function tradeMarkers(trades: readonly IndexTrade[], bars: readonly Bar[]): ChartMarker[] {
  /** Start of the newest candle that began at or before a moment. */
  const candleAt = (iso: string | null) => {
    const at = iso == null ? Number.NaN : Date.parse(iso) / 1000
    return bars.findLast((b) => b.time <= at)?.time
  }
  return trades.flatMap((t) => {
    const marks: ChartMarker[] = []
    const opened = candleAt(t.openedAt)
    const closed = candleAt(t.closedAt)
    const name = TRADE_TYPE_LABELS[t.type]
    if (opened !== undefined) {
      marks.push({ time: opened, kind: t.side === 'BUY' ? 'long' : 'short', text: name })
    }
    if (closed !== undefined) {
      marks.push({ time: closed, kind: 'note', text: signedRupees(t.netRupees) })
    }
    return marks
  })
}

/** What one leg is, for example "Buy 25,300 call" or "Sell futures". */
export function legName(leg: IndexLeg): string {
  const side = leg.side === 'BUY' ? 'Buy' : 'Sell'
  if (leg.kind === 'FUT') return `${side} futures`
  return `${side} ${indexPrice(leg.strike)} ${leg.kind === 'CE' ? 'call' : 'put'}`
}

/** Plain words for how a trade ended. */
export const INDEX_EXIT_LABELS: Record<IndexExitReason, string> = {
  TARGET: 'Target reached',
  STOP: 'Stopped out',
  TIME: 'Time was up',
  EXPIRY: 'Option expired',
}

/** How many trades a day the trader aims for with each type. Shown, never enforced. */
export const DAILY_AIM: Record<TradeType, string> = {
  SCALP: '10 to 20',
  INTRADAY: 'about 10',
  SWING: '2 to 5',
}

/** How many of some ended trades were won, for example "9 of 17 won". */
export function wonOf(t: IndexTally): string {
  return t.trades ? `${t.won} of ${t.trades} won` : 'No trade ended yet'
}

/** Ended trades added up. */
export function tally(trades: readonly IndexTrade[]): IndexTally {
  const ended = trades.filter((t) => t.state === 'CLOSED' && t.netRupees != null)
  const sum = (value: (t: IndexTrade) => number | null) =>
    ended.reduce((total, t) => total + (value(t) ?? 0), 0)
  return {
    trades: ended.length,
    won: ended.filter((t) => (t.netRupees ?? 0) > 0).length,
    netRupees: sum((t) => t.netRupees),
    chargesRupees: sum((t) => t.chargesRupees),
  }
}

/** Adds tallies, for example of every trade type. */
export function addTallies(tallies: readonly IndexTally[]): IndexTally {
  return tallies.reduce(
    (a, b) => ({
      trades: a.trades + b.trades,
      won: a.won + b.won,
      netRupees: a.netRupees + b.netRupees,
      chargesRupees: a.chargesRupees + b.chargesRupees,
    }),
    { trades: 0, won: 0, netRupees: 0, chargesRupees: 0 },
  )
}

/**
 * What the running trades would make if they ended now. Trades without a price are counted, never
 * taken as zero; the result is null when none has a price.
 */
export function openNow(trades: readonly IndexTrade[]): {
  rupees: number | null
  unpriced: number
} {
  const known = trades.flatMap((t) => (t.netRupees == null ? [] : [t.netRupees]))
  return {
    rupees: known.length ? known.reduce((a, b) => a + b, 0) : null,
    unpriced: trades.length - known.length,
  }
}

/** Running trades in both indexes that all go the same way are one bet: the two move together. */
export function oneBet(trades: readonly IndexTrade[]): boolean {
  const running = trades.filter((t) => t.state === 'OPEN')
  return (
    new Set(running.map((t) => t.market)).size > 1 && new Set(running.map((t) => t.side)).size === 1
  )
}

/** What one lot of a bought option costs and needs. Null without a price. */
export function optionCost(
  strike: number,
  price: number | null,
  kind: 'CE' | 'PE',
  spot: number | null,
  lotSize: number,
): { lot: number; breakEven: number; pointsNeeded: number } | null {
  if (price == null || spot == null) return null
  const breakEven = kind === 'CE' ? strike + price : strike - price
  return {
    lot: price * lotSize,
    breakEven,
    pointsNeeded: kind === 'CE' ? breakEven - spot : spot - breakEven,
  }
}

/** The strike nearest to the price. */
export function nearestStrike<T extends { strike: number }>(
  strikes: readonly T[],
  spot: number | null,
): T | undefined {
  if (spot == null) return undefined
  return strikes.reduce<T | undefined>(
    (best, s) => (!best || Math.abs(s.strike - spot) < Math.abs(best.strike - spot) ? s : best),
    undefined,
  )
}
