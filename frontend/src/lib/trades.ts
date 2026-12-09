import type {
  ExchangeOrderRow,
  ExitReason,
  Trade,
  TradeStatus,
  TradingMode,
} from '../api/autopilotTypes'
import { assetName, formatUsd } from './decisions'
import type { StateTone } from './discipline'

/**
 * Plain words for real trades (Phase 2c, ADR-0024). Every phrase the Autopilot and Positions &
 * Orders pages show about a trade lives here, so it can be tested and kept jargon-free.
 */

/** Short names for where trades go. */
export const MODE_LABELS: Readonly<Record<TradingMode, string>> = {
  PAPER: 'Practice only',
  EXCHANGE: 'Delta testnet',
}

/** One line under each mode choice. */
export const MODE_HINTS: Readonly<Record<TradingMode, string>> = {
  PAPER: 'Your rules check every signal and the app follows it on live prices. No orders are sent.',
  EXCHANGE:
    'Allowed trades are sent to Delta at once, with the stop-loss and take-profit on Delta. Test money only.',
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
  OTHER: 'Closed on Delta',
}

/**
 * Headline of a trade, for example "Buy Bitcoin · 25 contracts".
 *
 * @param trade the trade
 */
export function tradeHeadline(trade: Trade): string {
  const side = trade.direction === 'SHORT' ? 'Sell' : 'Buy'
  const size = trade.filledContracts > 0 ? trade.filledContracts : trade.contracts
  const unit = size === 1 ? 'contract' : 'contracts'
  return `${side} ${assetName(trade.symbol)} · ${size} ${unit}`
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
export function tradeResult(trade: Trade): TradeResult {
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
  SENT: 'Sent to Delta',
  ACCEPTED: 'Accepted by Delta',
  REJECTED: 'Not placed',
  UNCONFIRMED: 'No answer from Delta',
  FILLED: 'Entry filled',
  EXPIRED: 'Entry not filled in time',
  CANCELLED: 'Entry cancelled',
  CLOSED: 'Closed',
  MISMATCH: 'Delta and the app disagree',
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
 * One audit line for a trade step: the plain label, then the backend's detail.
 * The backend's detail sometimes already starts with the same words
 * ("Entry filled: 2 contracts at 2650"), so the label is not repeated then.
 */
export function stepText(type: string, detail: string): string {
  const label = TRADE_STEP_LABELS[type] ?? type
  if (!detail) return label
  return detail.toLowerCase().startsWith(label.toLowerCase()) ? detail : `${label}: ${detail}`
}
