import type { DecisionSummary, DecisionTrade } from '../api/insightsTypes'
import { plainResult, type ResultTone } from './decisions'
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

/**
 * The one ending the list shows: your own trade once it got in, else the idea on paper.
 *
 * @param d the read
 * @param price formats a price
 */
export function listResult(d: DecisionSummary, price: PriceFormat): ResultLine | null {
  return d.trade && d.trade.filledContracts > 0 ? ownTradeLine(d.trade, price) : paperLine(d, price)
}
