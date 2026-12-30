import type {
  ExchangeOrderRow,
  ExitReason,
  ManagementStage,
  Trade,
  TradePlan,
  TradeStatus,
  TradingMode,
} from '../api/autopilotTypes'
import { assetName, formatUsd } from './decisions'
import { formatClock } from './discipline'
import type { StateTone } from './discipline'
import { formatPrice } from './format'

/**
 * Plain words for real trades (Phase 2c, ADR-0024). Every phrase the Autopilot and Positions &
 * Orders pages show about a trade lives here, so it can be tested and kept jargon-free.
 */

/** Short names for where trades go. */
export const MODE_LABELS: Readonly<Record<TradingMode, string>> = {
  PAPER: 'Practice only',
  EXCHANGE: 'Real orders on Delta',
}

/** One line under each mode choice. */
export const MODE_HINTS: Readonly<Record<TradingMode, string>> = {
  PAPER: 'Your rules check every signal and the app follows it on live prices. No orders are sent.',
  EXCHANGE:
    'Allowed trades are sent at once to the Delta account chosen above, with the stop-loss and take-profit on Delta.',
}

/** A trade's status in a few words. */
export const TRADE_STATUS_LABELS: Readonly<Record<TradeStatus, string>> = {
  PLACING: 'Sending',
  UNCONFIRMED: 'Checking with Delta',
  REJECTED: 'Not placed',
  WAITING_FOR_ENTRY: 'Waiting for entry price',
  OPEN: 'Open',
  CLOSED: 'Closed',
  EXPIRED: 'Not filled',
  CANCELLED: 'Cancelled',
}

/**
 * Colour tone of a trade status: green while it runs as planned, amber while the app is unsure,
 * grey once it is over or never started.
 *
 * @param status trade status
 */
export function tradeTone(status: TradeStatus): StateTone | 'done' {
  switch (status) {
    case 'OPEN':
    case 'WAITING_FOR_ENTRY':
      return 'ok'
    case 'PLACING':
    case 'UNCONFIRMED':
      return 'wait'
    case 'REJECTED':
      return 'stop'
    default:
      return 'done'
  }
}

/** What closed a trade, in plain words. */
export const EXIT_REASON_LABELS: Readonly<Record<ExitReason, string>> = {
  STOP_LOSS: 'Stop-loss hit',
  TAKE_PROFIT: 'Take-profit hit',
  KILL_SWITCH: 'Closed by the kill switch',
  BREAK_EVEN: 'Stopped at break-even',
  TRAILING_STOP: 'Trailing stop hit',
  TIME_STOP: 'Closed: target 1 did not come in time',
  EARLY_EXIT: 'Closed early: the AI turned the other way',
  WEEKEND_CLOSE: 'Closed before the weekend',
  MADE_WAY: 'Closed to make room for another trade',
  MANUAL: 'Closed by you',
  OTHER: 'Closed on Delta',
}

/** Why the trade manager is closing a trade, finishing "Closing at market: ...". */
const CLOSING_BECAUSE: Partial<Record<ExitReason, string>> = {
  TIME_STOP: 'target 1 did not come in time',
  EARLY_EXIT: 'the AI now sees a setup the other way',
  WEEKEND_CLOSE: 'gold closes for the weekend soon and this trade was not in profit',
  MADE_WAY: 'another trade is ready on this market',
  MANUAL: 'you asked to close it',
}

/** Where the trade manager has an open trade, in a few words. */
export const STAGE_LABELS: Readonly<Record<ManagementStage, string>> = {
  INITIAL: 'Waiting for target 1',
  BREAK_EVEN: 'Stop at break-even',
  SECURED: 'Target 2 hit, profit locked',
  TRAILING: 'Trailing stop',
  EXITING: 'Closing',
}

/**
 * The stop-loss on Delta now: the trade manager's stop while it manages an open trade, else the
 * stop placed with the entry.
 *
 * @param trade the trade
 */
export function currentStop(trade: Trade): string {
  return trade.status === 'OPEN' && trade.plan ? trade.plan.stopNow : trade.stopPrice
}

/**
 * The final target now: the swing's when a scalp runs on as one (ADR-0121), else the one the trade
 * started with.
 *
 * @param trade the trade
 */
export function finalTarget(trade: Trade): string {
  return trade.plan?.runnerTarget ?? trade.takeProfitPrice
}

/**
 * Whether the trade has a single target where it closes in full. Fixed rules (the 5-day breakout,
 * the sideways trial, news trades) and adopted strategies trade that way, because they were tested
 * that way; the AI's own trades have TP1, TP2 and TP3.
 *
 * @param trade a waiting or open trade
 */
export function hasOneTarget(trade: Trade): boolean {
  if (trade.plan) {
    return (
      trade.plan.exitPlan !== 'STANDARD' ||
      Number(trade.plan.target1) === Number(trade.takeProfitPrice)
    )
  }
  // Before the entry fills only the planned targets are known: a single target is stored three times.
  return trade.target1 != null && trade.target1 === trade.target2 && trade.target1 === trade.target3
}

/** Name of the final target: "TP3" after TP1 and TP2, or "Target" when it is the only one. */
export function finalTargetName(trade: Trade): string {
  return hasOneTarget(trade) ? 'Target' : 'TP3'
}

/**
 * Where the trade manager has an open trade, in a few words ({@link STAGE_LABELS}); a trade with one
 * target does not wait for a "target 1".
 *
 * @param trade the trade
 * @param plan its state in the trade manager
 */
export function stageLabel(trade: Trade, plan: TradePlan): string {
  return plan.stage === 'INITIAL' && hasOneTarget(trade)
    ? 'Waiting for the target'
    : STAGE_LABELS[plan.stage]
}

/**
 * What the trade manager will do next with an open trade, in one or two plain sentences, or null
 * when the trade is not being managed (not open yet, or finished).
 *
 * @param trade the trade
 * @param nowMillis current time, injectable for tests
 */
export function planLine(trade: Trade, nowMillis = Date.now()): string | null {
  const plan = trade.plan
  if (!plan || trade.status !== 'OPEN') {
    return null
  }
  const target = formatPrice(plan.target1)
  const stop = formatPrice(plan.stopNow)
  if (plan.exitPlan !== 'STANDARD' && plan.stage !== 'EXITING') {
    return strategyPlanLine(plan, target, stop, nowMillis)
  }
  if (plan.runnerSince && plan.stage !== 'EXITING') {
    const goal = plan.runnerTarget ? ` Final target: ${formatPrice(plan.runnerTarget)}.` : ''
    return `Running on as a swing, because the 1 hour and 4 hour charts agree. The stop is at ${stop} and follows the 1 hour chart.${goal}`
  }
  switch (plan.stage) {
    case 'INITIAL': {
      if (plan.target1HitAt) {
        return `Target 1 reached. The stop moves to break-even as soon as the price leaves room for it.`
      }
      const half = Math.floor(plan.openContracts / 2)
      const action =
        half >= 1
          ? `takes ${half} of ${plan.openContracts} contracts off and moves the stop to break-even`
          : 'moves the stop to break-even'
      const timeLimit = plan.timeStopAt
        ? ` If ${target} is not reached by ${formatClock(plan.timeStopAt, nowMillis)}, it closes the trade.`
        : ''
      return `Next: at ${target} the app ${action}.${timeLimit}`
    }
    case 'BREAK_EVEN': {
      const taken =
        plan.partialContracts > 0
          ? `${plan.partialContracts} contracts taken off at target 1. `
          : ''
      return `${taken}The stop is at the entry price plus fees (${stop}), and will follow the price at each candle close.`
    }
    case 'SECURED':
      return `Target 2 reached. The stop is locked in profit at ${stop} and follows the price from here.`
    case 'TRAILING':
      return `The stop follows the price at each candle close; it is at ${stop} now.`
    case 'EXITING': {
      const why = plan.exitReason ? CLOSING_BECAUSE[plan.exitReason] : undefined
      return `Closing at market${why ? `: ${why}` : ''}. Delta confirms within about 20 seconds.`
    }
  }
}

/**
 * The plan of an adopted strategy's trade (ADR-0031): the stop and take-profit stay on Delta as
 * placed, the stop may move to the entry once, and the trade closes at the strategy's time limit.
 */
function strategyPlanLine(
  plan: TradePlan,
  target: string,
  stop: string,
  nowMillis: number,
): string {
  const closes = plan.timeStopAt
    ? `The strategy closes the trade at ${formatClock(plan.timeStopAt, nowMillis)} if the stop or take-profit has not been hit by then.`
    : 'No time limit: only the stop or take-profit closes it.'
  if (plan.exitPlan === 'FIXED_BREAK_EVEN' && plan.stage === 'INITIAL') {
    return `Next: at ${target} the stop moves to the entry price. ${closes}`
  }
  if (plan.stage === 'BREAK_EVEN') {
    return `The stop is at the entry price (${stop}). ${closes}`
  }
  return `This trade has one target and closes in full there. The stop stays as placed. ${closes}`
}

/**
 * Whether the Close button applies: an open position, or an entry still waiting on Delta.
 *
 * @param trade the trade
 */
export function canClose(trade: Trade): boolean {
  if (trade.status === 'WAITING_FOR_ENTRY') {
    return true
  }
  return trade.status === 'OPEN' && trade.plan?.stage !== 'EXITING'
}

/**
 * Headline of a trade, for example "Buy Bitcoin · 25 contracts".
 *
 * @param trade the trade
 */
export function tradeHeadline(
  trade: Pick<Trade, 'symbol' | 'direction' | 'contracts' | 'filledContracts'>,
): string {
  const side = trade.direction === 'SHORT' ? 'Sell' : 'Buy'
  const size = trade.filledContracts > 0 ? trade.filledContracts : trade.contracts
  const unit = size === 1 ? 'contract' : 'contracts'
  return `${side} ${assetName(trade.symbol)} · ${size} ${unit}`
}

/** Statuses that are still running: waiting for the entry, or open. */
const RUNNING: ReadonlySet<Trade['status']> = new Set([
  'WAITING_FOR_ENTRY',
  'OPEN',
  'PLACING',
  'UNCONFIRMED',
])

/** True while a trade is open or its entry can still fill. */
export function isRunning(trade: Pick<Trade, 'status'>): boolean {
  return RUNNING.has(trade.status)
}

/** The address of a trade's own page (ADR-0171); every place that shows a trade links there. */
export function tradePath(id: number): string {
  return `/positions/${id}`
}

/** How a trade turned out: text and colour. */
export interface TradeResult {
  text: string
  tone: 'gain' | 'loss' | 'neutral'
}

/**
 * The result line of a trade: what happened and, once closed, the money after fees.
 *
 * @param trade the trade
 */
export function tradeResult(
  trade: Pick<Trade, 'status' | 'note' | 'exitReason' | 'pnl' | 'fees'>,
): TradeResult {
  if (trade.status !== 'CLOSED') {
    return { text: trade.note ?? TRADE_STATUS_LABELS[trade.status], tone: 'neutral' }
  }
  const how = trade.exitReason ? EXIT_REASON_LABELS[trade.exitReason] : 'Closed'
  const money = Number(trade.pnl)
  if (trade.pnl == null || !Number.isFinite(money)) {
    return { text: how, tone: 'neutral' }
  }
  const fees = Number(trade.fees)
  const afterFees = Number.isFinite(fees) && fees > 0 ? ` after ${formatUsd(fees)} fees` : ''
  if (money === 0) {
    return { text: `${how} · broke even${afterFees}`, tone: 'neutral' }
  }
  const amount = formatUsd(Math.abs(money))
  return money > 0
    ? { text: `${how} · won ${amount}${afterFees}`, tone: 'gain' }
    : { text: `${how} · lost ${amount}${afterFees}`, tone: 'loss' }
}

/** Names of Delta order kinds. */
export const ORDER_KIND_LABELS: Readonly<Record<ExchangeOrderRow['kind'], string>> = {
  ENTRY: 'Entry',
  STOP_LOSS: 'Stop-loss',
  TAKE_PROFIT: 'Take-profit',
  OTHER: 'Other',
}

/** Names of the steps in a trade's history (TradeEventType in the backend). */
export const TRADE_STEP_LABELS: Readonly<Record<string, string>> = {
  PRICE_ALIGNED: 'Prices matched to Delta',
  SENT: 'Sent to Delta',
  ACCEPTED: 'Accepted by Delta',
  REJECTED: 'Not placed',
  UNCONFIRMED: 'No answer from Delta',
  FILLED: 'Entry filled',
  EXPIRED: 'Entry not filled in time',
  CANCELLED: 'Entry cancelled',
  CLOSED: 'Closed',
  RESULT_CORRECTED: 'Result corrected',
  PARTIAL_EXIT: 'Partial exit',
  STOP_MOVED: 'Stop moved',
  STOP_RESTORED: 'Stop put back',
  SWING_RUNNER: 'Runs on as a swing',
  EXIT_SENT: 'Closing',
  MISMATCH: 'Delta and the app disagree',
}

/** When a finished trade ended; one that never filled counts from when it was made. */
export function endedAt(trade: Trade): string {
  return trade.closedAt ?? trade.createdAt
}

/**
 * Finished trades by the time shown beside them, newest first. The server lists them by number, so
 * a trade that ran long would stand among older ones.
 */
export function newestFirst(trades: readonly Trade[]): Trade[] {
  return [...trades].sort((a, b) => Date.parse(endedAt(b)) - Date.parse(endedAt(a)))
}

/**
 * Counts the trades still running (waiting for entry or open), for the page heading.
 *
 * @param trades trades, any order
 */
export function runningCount(trades: readonly Trade[]): number {
  return trades.filter((t) =>
    ['PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN'].includes(t.status),
  ).length
}

/**
 * The backend's stored sentence made easy to read: prices with at most two decimals, percentages
 * left alone, "1 contract", and the reason of a close in words instead of its code.
 */
function plainDetail(detail: string): string {
  return detail
    .replace(/\d+\.\d{3,}(?![\d%])/g, (n) => String(Math.round(Number(n) * 100) / 100))
    .replace(/\b1 contracts\b/g, '1 contract')
    .replace(/\(([A-Z_]+)\)/g, (all, code: string) =>
      Object.hasOwn(EXIT_REASON_LABELS, code)
        ? `(${EXIT_REASON_LABELS[code as ExitReason].replace(/^Closed:? /, '')})`
        : all,
    )
}

/**
 * One audit line for a trade step: the plain label, then the backend's detail.
 * The backend's detail sometimes already starts with the same words
 * ("Entry filled: 2 contracts at 2650"), so the label is not repeated then.
 */
export function stepText(type: string, stored: string): string {
  const detail = plainDetail(stored)
  if (type === 'PARTIAL_EXIT' && detail) {
    // Legacy fills predate the second target. Current messages identify the target
    // themselves, or describe a refusal without naming a target.
    return /^Took [1-9][0-9]* of /i.test(detail) ? `Target 1: ${detail}` : detail
  }
  const label = TRADE_STEP_LABELS[type] ?? type
  if (!detail) return label
  return detail.toLowerCase().startsWith(label.toLowerCase()) ? detail : `${label}: ${detail}`
}

/**
 * How much of a trade's size is filled (U04): "5 contracts", or "3 of 5 contracts filled" while
 * the entry is only partly filled, so a part fill never looks like a full one.
 *
 * @param trade the trade
 */
export function contractsLine(trade: Trade): string {
  const unit = (n: number) => (n === 1 ? 'contract' : 'contracts')
  if (trade.filledContracts > 0 && trade.filledContracts < trade.contracts) {
    return `${trade.filledContracts} of ${trade.contracts} ${unit(trade.contracts)} filled`
  }
  const size = trade.filledContracts > 0 ? trade.filledContracts : trade.contracts
  return `${size} ${unit(size)}`
}

/**
 * The money column of a finished trade (U04): the result after fees; "Unknown" for a closed trade
 * whose result Delta has not confirmed (never a made-up zero); "No fill" for one that never
 * entered, so it is not read as a break-even.
 *
 * @param trade the trade
 */
export function finishedMoney(trade: Trade): { text: string; value: number | null } {
  const money = trade.pnl == null ? NaN : Number(trade.pnl)
  if (Number.isFinite(money)) return { text: '', value: money }
  if (trade.status === 'CLOSED') return { text: 'Unknown', value: null }
  if (trade.filledContracts > 0) return { text: 'Unknown', value: null }
  return { text: 'No fill', value: null }
}
