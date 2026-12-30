import type { ChartTimeframe } from '../api/types'
import type { Trade, TradeStep } from '../api/autopilotTypes'
import { bucketStart, type ChartLevel, type ChartMarker, type PlanZone } from './candles'
import { formatSignedUsd, moneyTone, type LivePnl } from './money'
import { signedPoints } from './scorecard'
import { currentStop, finalTarget, finalTargetName, hasOneTarget } from './trades'
import { TRADE_TYPE_HINTS, TRADE_TYPE_LABELS } from './tradeTypes'

/**
 * The open trade drawn live on the Instrument chart (ADR-0033): its entry, the stop-loss on Delta
 * now (which the trade manager moves), the targets, and short notes where the manager acted. All
 * from data the trade already has: the trade, its manager plan and its audit log.
 */

/** Statuses that still belong on the chart: waiting for the entry, or open. */
const LIVE: ReadonlySet<Trade['status']> = new Set(['WAITING_FOR_ENTRY', 'OPEN'])

/**
 * Every trade on this instrument that is waiting or open, newest first: a scalp and a swing can run
 * at the same time, and each belongs on the chart (ADR-0114).
 *
 * @param trades recent trades, any order
 * @param symbol instrument symbol
 */
export function liveTradesOn(trades: readonly Trade[], symbol: string): Trade[] {
  return trades
    .filter((t) => t.symbol === symbol && LIVE.has(t.status))
    .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))
}

/**
 * The trade that gets the shaded boxes and the step notes: the newest open one, because money is at
 * risk there, else the newest waiting one.
 *
 * @param trades the instrument's running trades, newest first
 */
export function mainTrade(trades: readonly Trade[]): Trade | undefined {
  return trades.find((t) => t.status === 'OPEN') ?? trades[0]
}

/** A running trade with its profit or loss at the live price; null while that is not known. */
export interface LiveTradeResult {
  trade: Trade
  pnl: LivePnl | null
}

/**
 * How a running trade stands now, for example "+$4.20 (+84 pts)". An open trade without a fresh price
 * says so; it is never shown as zero.
 *
 * @param trade the trade
 * @param pnl its result at the live price, or null
 */
export function liveResultText(trade: Trade, pnl: LivePnl | null): string {
  if (trade.status !== 'OPEN') return 'Waiting for entry'
  if (!pnl) return 'No live price'
  const points = signedPoints(pnl.points)
  return pnl.usd === null ? points : `${formatSignedUsd(pnl.usd)} (${points})`
}

/** Text colour of {@link liveResultText}: green when up, red when down, grey when unknown. */
export function liveResultTone(pnl: LivePnl | null): string {
  return moneyTone(pnl ? (pnl.usd ?? pnl.points) : null)
}

/**
 * Names a running trade in the corner of the chart: "Buy", "Buy · Swing" or "Buy · Swing #13".
 *
 * @param trade the trade
 * @param withId whether to add its number, as on its lines
 */
export function liveTradeName(trade: Trade, withId: boolean): string {
  const side = trade.direction === 'SHORT' ? 'Sell' : 'Buy'
  const rest = prefixOf(trade, { withId }).trim()
  return rest ? `${side} · ${rest}` : side
}

/** The stop line's title for where the trade manager has the trade. */
function stopTitle(trade: Trade): string {
  switch (trade.status === 'OPEN' ? trade.plan?.stage : undefined) {
    case 'BREAK_EVEN':
      return 'SL (break-even)'
    case 'SECURED':
      return 'SL (profit locked)'
    case 'TRAILING':
      return 'SL (trailing)'
    default:
      return 'SL'
  }
}

/** Where the trade went in or will go in. */
function entryOf(trade: Trade): number {
  return Number(trade.entryPrice ?? trade.plannedEntry)
}

/** A positive price, or NaN for missing, zero or unreadable ones. */
function priceOf(value: string | null | undefined): number {
  const n = Number(value ?? NaN)
  return Number.isFinite(n) && n > 0 ? n : NaN
}

/**
 * How the trade's lines are labelled: its type and, when several trades share the chart, its
 * number, so "Swing #12 TP1" and "Scalp #13 TP1" can be told apart.
 */
export interface LiveTradeLabel {
  /** Add the trade's number; set when more than one trade is drawn. */
  withId?: boolean
}

/** "Swing #12 " or "Swing " or "" in front of every line of a trade. */
function prefixOf(trade: Trade, label: LiveTradeLabel): string {
  const type = trade.tradeType ? TRADE_TYPE_LABELS[trade.tradeType] : ''
  const id = label.withId ? `#${trade.id}` : ''
  const head = [type, id].filter(Boolean).join(' ')
  return head ? `${head} ` : ''
}

/**
 * Lines for the trade: entry, the stop-loss now (SL), and TP1, TP2 and TP3 while each is still
 * ahead. TP3 is the take-profit order on Delta. TP1 and TP2 come from the trade manager once the
 * entry fills, and from the plan before that, so a waiting trade shows its targets too. A trade with
 * one target gets one line, named "Target".
 *
 * @param trade a waiting or open trade
 * @param label whether to number the lines (several trades on one chart)
 */
export function liveTradeLevels(trade: Trade, label: LiveTradeLabel = {}): ChartLevel[] {
  const waiting = trade.status === 'WAITING_FOR_ENTRY'
  const prefix = prefixOf(trade, label)
  const note = trade.tradeType ? TRADE_TYPE_HINTS[trade.tradeType] : undefined
  const line = (price: number, title: string, kind: ChartLevel['kind']): ChartLevel =>
    note
      ? { price, title: `${prefix}${title}`, kind, note }
      : { price, title: `${prefix}${title}`, kind }
  const side = trade.direction === 'SHORT' ? 'sell' : 'buy'
  const levels: ChartLevel[] = [
    line(entryOf(trade), `Entry (${side}${waiting ? ', waiting' : ''})`, 'entry'),
    line(Number(currentStop(trade)), stopTitle(trade), 'stop'),
  ]
  const plan = trade.plan
  const takeProfit = Number(finalTarget(trade))
  // Target 1 while it is still ahead: the manager's (moved with fills) or the plan's.
  const target1 = plan ? priceOf(plan.target1) : priceOf(trade.target1)
  const target1Ahead = plan
    ? plan.exitPlan === 'STANDARD' && plan.stage === 'INITIAL' && !plan.target1HitAt
    : true
  const oneTarget = hasOneTarget(trade)
  if (!oneTarget && target1Ahead && Number.isFinite(target1) && target1 !== takeProfit) {
    levels.push(line(target1, 'TP1', 'target'))
  }
  // Target 2 (smarter exits, ADR-0041) while it is still ahead.
  const target2 = priceOf(plan ? plan.target2 : trade.target2)
  const target2Ahead = plan ? !plan.target2HitAt : true
  if (
    !oneTarget &&
    target2Ahead &&
    Number.isFinite(target2) &&
    target2 !== takeProfit &&
    target2 !== target1
  ) {
    levels.push(line(target2, 'TP2', 'target'))
  }
  levels.push(line(takeProfit, finalTargetName(trade), 'target'))
  return levels
}

/**
 * Lines for every live trade on the chart; numbered when there is more than one.
 *
 * @param trades the instrument's waiting and open trades
 */
export function liveTradesLevels(trades: readonly Trade[]): ChartLevel[] {
  const withId = trades.length > 1
  return trades.flatMap((t) => liveTradeLevels(t, { withId }))
}

/**
 * The shaded boxes for the trade: red from the entry to the stop now, green to the targets. Once
 * the stop has moved past the entry there is no risk left, so the red box disappears.
 *
 * @param trade a waiting or open trade
 * @param timeframe the chart's candle size
 */
export function liveTradeZone(trade: Trade, timeframe: ChartTimeframe): PlanZone {
  const entry = entryOf(trade)
  const stop = Number(currentStop(trade))
  const long = trade.direction === 'LONG'
  const riskLeft = long ? stop < entry : stop > entry
  const takeProfit = Number(finalTarget(trade))
  const planned = trade.plan ? priceOf(trade.plan.target1) : priceOf(trade.target1)
  const target1 = Number.isFinite(planned) ? planned : takeProfit
  return {
    from: bucketStart(Date.parse(trade.openedAt ?? trade.createdAt) / 1000, timeframe),
    entry,
    stop: riskLeft ? stop : entry,
    target1: Math.abs(target1 - entry) <= Math.abs(takeProfit - entry) ? target1 : takeProfit,
    lastTarget: takeProfit,
  }
}

/**
 * A short chart note for one audit step, or null for steps that do not belong on the chart.
 *
 * @param step one row of the trade's audit log
 */
export function noteText(step: TradeStep): string | null {
  switch (step.type) {
    case 'FILLED':
      return 'Entry filled'
    case 'PARTIAL_EXIT': {
      const fill = /^Target ([12]): took [1-9][0-9]* of /i.exec(step.detail)
      return fill ? `Target ${fill[1]} hit, part taken off` : null
    }
    case 'STOP_MOVED':
      // Kept short so labels fit on the chart; the full text is on the Positions page.
      if (step.detail.startsWith('Stop moved to break-even')) return 'Stop to break-even'
      if (step.detail.startsWith('Trailing stop moved')) return 'Stop trailed'
      if (step.detail.startsWith('Strategy moved the stop to the entry')) return 'Stop to entry'
      return 'Stop moved'
    case 'STOP_RESTORED':
      return 'Stop put back on Delta'
    case 'SWING_RUNNER':
      return 'Runs on as a swing'
    case 'EXIT_SENT':
      return 'Closing at market'
    default:
      return null
  }
}

/**
 * Notes on the candles where the trade manager acted, for example "Stop moved to break-even".
 * Steps on the same candle share one note ("Target 1 hit: part taken off · Stop moved to
 * break-even"), so their labels do not overlap on the chart.
 *
 * @param steps the trade's audit log, oldest first
 * @param timeframe the chart's candle size
 */
export function liveTradeNotes(
  steps: readonly TradeStep[],
  timeframe: ChartTimeframe,
): ChartMarker[] {
  const byCandle = new Map<number, string[]>()
  for (const step of steps) {
    const text = noteText(step)
    if (text) {
      const time = bucketStart(Date.parse(step.at) / 1000, timeframe)
      byCandle.set(time, [...(byCandle.get(time) ?? []), text])
    }
  }
  return [...byCandle].map(([time, texts]) => ({ time, kind: 'note', text: texts.join(' · ') }))
}
