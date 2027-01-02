import type { DecisionDetail, DecisionSummary, DecisionTrade } from '../api/insightsTypes'
import { assetName, plainResult, type ResultTone } from './decisions'
import { TRADE_STATUS_LABELS, tradeResult } from './trades'

/**
 * How an idea on AI Insights ended (ADR-0020, amendment 1). An idea can have two endings: your own
 * trade on Delta, and the same idea followed on paper. They close at different prices, so every
 * line says which of the two it is about.
 */

/** Formats a price for display, rounded to the instrument's tick. */
type PriceFormat = (value: string | null | undefined) => string

/** A result line and its colour. */
export interface ResultLine {
  text: string
  tone: ResultTone
}

/**
 * Your own trade in one line, for example "Your trade: in at 96,010.0, closed at 96,420.5 ·
 * Trailing stop hit · won $1.65 after $0.40 fees".
 *
 * @param trade your order from the idea
 * @param price formats a price
 */
export function ownTradeLine(trade: DecisionTrade, price: PriceFormat): ResultLine {
  if (trade.filledContracts === 0 || trade.entryPrice == null) {
    return { text: `Your order: ${TRADE_STATUS_LABELS[trade.status]}`, tone: 'neutral' }
  }
  const entry = `Your trade: in at ${price(trade.entryPrice)}`
  if (trade.status !== 'CLOSED') {
    return { text: `${entry} · ${TRADE_STATUS_LABELS[trade.status]}`, tone: 'neutral' }
  }
  const exit =
    trade.exitPrice == null ? 'closing price not known' : `closed at ${price(trade.exitPrice)}`
  const result = tradeResult(trade)
  return { text: `${entry}, ${exit} · ${result.text}`, tone: result.tone }
}

/**
 * The idea followed on paper in one line, for example "On paper: closed at 66,500.5 · Stop-loss hit
 * · lost $50.00". Null for a read without a trade idea.
 *
 * @param d the read
 * @param price formats a price
 */
export function paperLine(d: DecisionSummary, price: PriceFormat): ResultLine | null {
  const result = plainResult(d.signalStatus, d.resultUsd)
  if (!result) return null
  const exit = d.paperExit == null ? '' : `closed at ${price(d.paperExit)} · `
  return { text: `On paper: ${exit}${result.text}`, tone: result.tone }
}

/** Why a rule stopped an idea, finishing "Not traded: ...". The market's name replaces {market}. */
const STOPPED_BECAUSE: Readonly<Record<string, string>> = {
  KILLED: 'the stop button was on',
  LOCKED_FOR_DAY: 'trading was over for the day',
  PAUSED: 'the autopilot was paused',
  BLACKOUT: 'big news was close',
  COOLDOWN: 'taking a break after losses',
  MAX_OPEN_POSITIONS: 'too many trades were open',
  ALREADY_IN_TRADE: 'already in a {market} trade',
  LOW_SCORE: 'the score was below your minimum',
  STALE_DECISION: 'the idea came too late',
  NO_LIVE_PRICE: 'no live price at that moment',
  SHARED_RISK: 'an open trade already used the risk both markets share',
  EXCHANGE_NOT_VERIFIED: 'the app was still checking Delta',
  RISK_TOO_SMALL: 'your limits left no risk for it',
}

/** How an order that never got in ended, finishing "Not traded: ...". */
const NO_FILL: Partial<Record<DecisionTrade['status'], string>> = {
  REJECTED: 'the order was not placed',
  EXPIRED: 'the order was not filled',
  CANCELLED: 'the order was cancelled',
}

/**
 * Why a trade idea did not become a trade on your account, for example "Not traded: already in a
 * gold trade". Null when it was traded, when its order still waits, for a read without an idea, and
 * when nothing was recorded about it (ADR-0020, amendment 2).
 *
 * @param d the read
 */
export function notTradedLine(d: DecisionSummary): string | null {
  if (d.outcome !== 'SIGNAL') return null
  if (d.trade) {
    const why = d.trade.filledContracts > 0 ? null : NO_FILL[d.trade.status]
    return why ? `Not traded: ${why}` : null
  }
  if (!d.check) return null
  if (d.check.allowed) {
    return d.check.mode === 'PAPER'
      ? 'Not traded: practice only was on'
      : 'Not traded: it passed the checks, but no order was placed'
  }
  const market = assetName(d.symbol)
  const why = d.check.vetoes.map((code) =>
    (STOPPED_BECAUSE[code] ?? 'a safety rule stopped it').replace(
      '{market}',
      market === 'Gold' ? 'gold' : market,
    ),
  )
  return `Not traded: ${[...new Set(why)].join('; ') || 'a safety rule stopped it'}`
}

/**
 * The one ending the list shows: your own trade once it got in, else the idea on paper.
 *
 * @param d the read
 * @param price formats a price
 */
export function listResult(d: DecisionSummary, price: PriceFormat): ResultLine | null {
  return d.trade && d.trade.filledContracts > 0 ? ownTradeLine(d.trade, price) : paperLine(d, price)
}

/**
 * Whether the AI was asked for a read, in plain words. A request the app stopped itself, one that
 * Claude refused and one that failed on the way are different things.
 *
 * @param detail the read, its recorded AI call and why it was skipped
 */
export function requestEvidence({
  summary,
  ai,
  skipDetail,
}: Pick<DecisionDetail, 'summary' | 'ai' | 'skipDetail'>) {
  if (summary.skipReason === 'AI_UNAVAILABLE') {
    if (!ai && /^(AI_DISABLED|AI_REQUEST_BLOCKED|AI_BUDGET_EXHAUSTED):/.test(skipDetail ?? ''))
      return 'The app did not send the AI request'
    if (/^AI_ERROR: Claude API error [0-9]{3}/.test(skipDetail ?? ''))
      return 'Claude refused the AI request'
    return ai ? 'AI asked, but no usable answer' : 'AI not available'
  }
  return ai ? 'AI asked' : 'AI not asked'
}
