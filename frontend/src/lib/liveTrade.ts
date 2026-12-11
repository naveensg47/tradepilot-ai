import type { ChartTimeframe } from '../api/types'
import type { Trade, TradeStep } from '../api/autopilotTypes'
import { bucketStart, type ChartLevel, type ChartMarker, type PlanZone } from './candles'
import { currentStop } from './trades'

/**
 * The open trade drawn live on the Instrument chart (ADR-0033): its entry, the stop-loss on Delta
 * now (which the trade manager moves), the targets, and short notes where the manager acted. All
 * from data the trade already has: the trade, its manager plan and its audit log.
 */

/** Statuses that still belong on the chart: waiting for the entry, or open. */
const LIVE: ReadonlySet<Trade['status']> = new Set(['WAITING_FOR_ENTRY', 'OPEN'])

/**
 * The newest trade on this instrument that is waiting or open, or undefined.
 *
 * @param trades recent trades, any order
 * @param symbol instrument symbol
 */
export function liveTradeOn(trades: readonly Trade[], symbol: string): Trade | undefined {
  return trades
    .filter((t) => t.symbol === symbol && LIVE.has(t.status))
    .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))[0]
}

/** The stop line's title for where the trade manager has the trade. */
function stopTitle(trade: Trade): string {
  switch (trade.status === 'OPEN' ? trade.plan?.stage : undefined) {
    case 'BREAK_EVEN':
      return 'Stop (break-even)'
    case 'SECURED':
      return 'Stop (profit locked)'
    case 'TRAILING':
      return 'Stop (trailing)'
    default:
      return 'Stop-loss'
  }
}

/** Where the trade went in or will go in. */
function entryOf(trade: Trade): number {
  return Number(trade.entryPrice ?? trade.plannedEntry)
}

/**
 * Lines for the trade: entry, current stop, target 1 while it is still ahead, and the take-profit.
 *
 * @param trade a waiting or open trade
 */
export function liveTradeLevels(trade: Trade): ChartLevel[] {
  const waiting = trade.status === 'WAITING_FOR_ENTRY'
  const levels: ChartLevel[] = [
    { price: entryOf(trade), title: waiting ? 'Entry (waiting)' : 'Your entry', kind: 'entry' },
    { price: Number(currentStop(trade)), title: stopTitle(trade), kind: 'stop' },
  ]
  const plan = trade.plan
  const target1 = plan ? Number(plan.target1) : NaN
  if (
    plan &&
    plan.exitPlan === 'STANDARD' &&
    plan.stage === 'INITIAL' &&
    !plan.target1HitAt &&
    target1 !== Number(trade.takeProfitPrice)
  ) {
    levels.push({ price: target1, title: 'Target 1', kind: 'target' })
  }
  // Target 2 (smarter exits, ADR-0041) while it is still ahead.
  const target2 = plan?.target2 ? Number(plan.target2) : NaN
  if (
    plan &&
    Number.isFinite(target2) &&
    target2 > 0 &&
    !plan.target2HitAt &&
    target2 !== Number(trade.takeProfitPrice)
  ) {
    levels.push({ price: target2, title: 'Target 2', kind: 'target' })
  }
  levels.push({ price: Number(trade.takeProfitPrice), title: 'Take-profit', kind: 'target' })
  return levels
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
  const takeProfit = Number(trade.takeProfitPrice)
  const target1 = trade.plan ? Number(trade.plan.target1) : takeProfit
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
    case 'PARTIAL_EXIT':
      return step.detail.startsWith('Target 1:') ? 'Target 1 hit, part taken off' : null
    case 'STOP_MOVED':
      // Kept short so labels fit on the chart; the full text is on the Positions page.
      if (step.detail.startsWith('Stop moved to break-even')) return 'Stop to break-even'
      if (step.detail.startsWith('Trailing stop moved')) return 'Stop trailed'
      if (step.detail.startsWith('Strategy moved the stop to the entry')) return 'Stop to entry'
      return 'Stop moved'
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
