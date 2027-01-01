import type {
  PastDay,
  PastDayEnd,
  PastDayRead,
  PastDayResult,
  PastDayTrade,
} from '../api/pastDayTypes'
import type { Bar, ChartLevel, ChartMarker, PlanZone } from './candles'
import { seconds } from './dayReplay'
import { signedRupees } from './indexes'
import { formatSignedUsd } from './money'
import { TRADE_TYPE_LABELS } from './tradeTypes'

/**
 * Trading a past day again (ADR-0200): what may be shown at a moment of it. Pure functions. The one
 * rule: nothing that happened after the clock's time is ever shown before the day is over.
 */

/** Length of the day's candles, in seconds. */
export const CANDLE_SECONDS = 300

/** Key of the AI's part of a day. */
export function aiKey(market: string, day: string) {
  return ['past-day', market, day, 'ai'] as const
}

/** Who made a trade. */
export type Trader = 'OWN' | 'RULES' | 'AI'

/** Plain names of the traders. */
export const TRADER_NAMES: Record<Trader, string> = {
  OWN: 'You',
  RULES: 'Strategies',
  AI: 'The AI',
}

/** Plain words for how a trade ended. */
export const END_LABELS: Record<PastDayEnd, string> = {
  TARGET: 'Target reached',
  STOP: 'Stopped out',
  BREAK_EVEN: 'Closed at the entry',
  TIME: 'Time was up',
  EXPIRY: 'Option expired',
  HAND: 'Closed by you',
  OPEN: 'Still running',
}

/** A day in words, for example "Wed 30 Dec". */
export function dayLabel(iso: string): string {
  return new Date(`${iso}T00:00:00Z`).toLocaleDateString('en-GB', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    timeZone: 'UTC',
  })
}

/** Something that happened, for the list beside the chart. */
export interface PastDayMoment {
  at: number
  who: Trader
  title: string
  text: string
  money?: number
}

/** A trader's result at a moment. */
export interface PastDayScore {
  money: number
  ended: number
  won: number
  running: number
}

/** A result in the day's currency, with its sign. */
export function dayMoney(value: number, currency: 'USD' | 'INR'): string {
  return currency === 'INR' ? signedRupees(value) : formatSignedUsd(value)
}

/** A price with as many decimals as its size needs. */
export function dayPrice(value: number): string {
  return value.toLocaleString('en-US', { maximumFractionDigits: value < 10_000 ? 2 : 0 })
}

/** The day's candles for the chart; the source has no volume. */
export function pastDayBars(day: PastDay): Bar[] {
  return day.chart.candles.map((c) => ({
    time: seconds(c.start),
    open: c.open,
    high: c.high,
    low: c.low,
    close: c.close,
    volume: 0,
  }))
}

/** Candles that had closed by a moment; the running one would give its high and low away. */
export function closedBars(bars: readonly Bar[], clock: number): Bar[] {
  return bars.filter((b) => b.time + CANDLE_SECONDS <= clock)
}

/** Trades that had been opened by a moment. */
export function openedBy(trades: readonly PastDayTrade[], clock: number): PastDayTrade[] {
  return trades.filter((t) => seconds(t.openedAt) <= clock)
}

/** Whether a trade's end may be shown: it had ended, or the whole day is over. */
export function endKnown(trade: PastDayTrade, clock: number, closes: number): boolean {
  return clock >= closes || (trade.closedAt != null && seconds(trade.closedAt) <= clock)
}

/** A trader's result at a moment: ended trades only, and everything once the day is over. */
export function scoreAt(
  trades: readonly PastDayTrade[],
  clock: number,
  closes: number,
): PastDayScore {
  const score: PastDayScore = { money: 0, ended: 0, won: 0, running: 0 }
  for (const t of openedBy(trades, clock)) {
    const known = endKnown(t, clock, closes)
    if (known) score.money += t.money
    if (known && t.ended !== 'OPEN') {
      score.ended += 1
      score.won += t.money > 0 ? 1 : 0
    } else {
      score.running += 1
    }
  }
  return score
}

/** A trade in a few words, for example "Scalp buy". */
export function tradeWords(t: Pick<PastDayTrade, 'type' | 'side'>): string {
  return `${TRADE_TYPE_LABELS[t.type]} ${t.side === 'BUY' ? 'buy' : 'sell'}`
}

/** Entries and exits known at a moment, on the candles they happened in. */
export function dayMarkers(
  trades: readonly PastDayTrade[],
  bars: readonly Bar[],
  clock: number,
  currency: 'USD' | 'INR',
): ChartMarker[] {
  const candleAt = (at: number) =>
    bars.findLast((b) => b.time <= at && at < b.time + CANDLE_SECONDS * 2)?.time
  return openedBy(trades, clock).flatMap((t) => {
    const marks: ChartMarker[] = []
    const opened = candleAt(seconds(t.openedAt))
    if (opened !== undefined) {
      marks.push({
        time: opened,
        kind: t.side === 'BUY' ? 'long' : 'short',
        text: TRADE_TYPE_LABELS[t.type],
      })
    }
    if (t.closedAt != null && seconds(t.closedAt) <= clock) {
      // The price that ended it belongs to the minute before.
      const closed = candleAt(seconds(t.closedAt) - 1)
      if (closed !== undefined) {
        marks.push({ time: closed, kind: 'note', text: dayMoney(t.money, currency) })
      }
    }
    return marks
  })
}

/** Entry, stop and target of one trade as chart lines. */
export function dayLines(t: PastDayTrade | undefined): ChartLevel[] {
  if (!t) return []
  const lines: [number | null, string, ChartLevel['kind']][] = [
    [t.entry, `Entry (${TRADE_TYPE_LABELS[t.type].toLowerCase()})`, 'entry'],
    [t.stop, 'Stop-loss', 'stop'],
    [t.target, 'Target', 'target'],
  ]
  return lines.flatMap(([price, title, kind]) =>
    price == null ? [] : [{ price, title, kind, note: t.reason }],
  )
}

/** The chosen trade's risk and reward as a shaded zone; null without both a stop and a target. */
export function dayZone(t: PastDayTrade | undefined, bars: readonly Bar[]): PlanZone | null {
  if (!t || t.stop == null || t.target == null) return null
  const from = bars.findLast((b) => b.time <= seconds(t.openedAt))?.time
  return from === undefined
    ? null
    : { from, entry: t.entry, stop: t.stop, target1: t.target, lastTarget: t.target }
}

/** The trade whose lines are drawn: the newest one still running at the moment. */
export function runningTrade(
  trades: readonly PastDayTrade[],
  clock: number,
): PastDayTrade | undefined {
  return openedBy(trades, clock).findLast((t) => t.closedAt == null || seconds(t.closedAt) > clock)
}

/** What the AI decided, in plain words. */
function readTitle(r: PastDayRead): string {
  switch (r.action) {
    case 'BUY':
      return 'wants to buy'
    case 'SELL':
      return 'wants to sell'
    case 'WAIT':
      return `waits to ${r.waiting
        .map((w) => `${w.side === 'BUY' ? 'buy' : 'sell'} at ${dayPrice(w.price)}`)
        .join(', or ')}`
    case 'NONE':
      return 'stays out'
    case 'FAILED':
      return 'gave no answer'
  }
}

/** Everything one trader did, oldest first. Ends after the day are left to the trade list. */
export function momentsOf(
  who: Trader,
  result: PastDayResult,
  currency: 'USD' | 'INR',
  reads: readonly PastDayRead[] = [],
): PastDayMoment[] {
  const name = TRADER_NAMES[who]
  return [
    ...reads.map((r) => ({
      at: seconds(r.at),
      who,
      title: `${name} ${readTitle(r)}`,
      text: r.words ?? '',
    })),
    ...result.trades.flatMap((t) => [
      {
        at: seconds(t.openedAt),
        who,
        title: `${tradeWords(t)} at ${dayPrice(t.entry)}`,
        text: `${t.strategy}. ${t.reason}`,
      },
      ...(t.closedAt == null
        ? []
        : [
            {
              at: seconds(t.closedAt),
              who,
              title: `${tradeWords(t)} closed`,
              text: `${END_LABELS[t.ended]}, ${dayMoney(t.money, currency)}`,
              money: t.money,
            },
          ]),
    ]),
    ...result.missed.map((m) => ({
      at: seconds(m.at),
      who,
      title: `Not taken: ${m.what}`,
      text: m.why,
    })),
  ].sort((a, b) => a.at - b.at)
}
