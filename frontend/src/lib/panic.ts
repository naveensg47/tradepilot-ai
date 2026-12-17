import type { ExchangeAccount, ExchangePosition, KillSummary } from '../api/autopilotTypes'

/**
 * Pure helpers for the phone Panic page (ADR-0051). The page shows what is open first, so the
 * decision to close everything is an informed one, then one button that needs a long hold.
 */

/** How long the panic button must be held: long enough that a pocket tap does nothing. */
export const PANIC_HOLD_MS = 2000

/**
 * Points an open position is up (positive) or down (negative) at the given price, in the trade's
 * favour: a short gains when the price falls.
 *
 * @param position the position as Delta shows it
 * @param lastPrice the latest price, as text from the live stream
 * @returns the points, or null when the entry or the price is unknown
 */
export function pointsInFavour(
  position: ExchangePosition,
  lastPrice: string | null,
): number | null {
  if (position.entryPrice == null || lastPrice == null) return null
  const entry = Number(position.entryPrice)
  const last = Number(lastPrice)
  if (!Number.isFinite(entry) || !Number.isFinite(last)) return null
  const move = last - entry
  return position.side === 'SHORT' ? -move : move
}

/**
 * Points with a sign and at most two decimals: "+4.5 pts", "−120 pts", "0 pts"; "–" when unknown.
 *
 * @param points points in the trade's favour
 */
export function formatPoints(points: number | null): string {
  if (points == null || !Number.isFinite(points)) return '–'
  const rounded = Math.round(points * 100) / 100
  if (rounded === 0) return '0 pts'
  const text = Math.abs(rounded).toLocaleString('en-US', { maximumFractionDigits: 2 })
  return `${rounded > 0 ? '+' : '−'}${text} pts`
}

/**
 * The one-line question above the button, for example "Close 2 trades, cancel 3 orders and stop
 * the autopilot?".
 *
 * @param positions open positions on Delta
 * @param orders waiting orders on Delta
 */
export function panicQuestion(positions: number, orders: number): string {
  const parts: string[] = []
  if (positions > 0) parts.push(`close ${positions} ${positions === 1 ? 'trade' : 'trades'}`)
  if (orders > 0) parts.push(`cancel ${orders} ${orders === 1 ? 'order' : 'orders'}`)
  parts.push('stop the autopilot')
  const sentence =
    parts.length === 1 ? parts[0] : `${parts.slice(0, -1).join(', ')} and ${parts.at(-1)}`
  return `${sentence.charAt(0).toUpperCase()}${sentence.slice(1)}?`
}

/** What is open on Delta, or that it is not known (U13: an unreadable exchange is never "0"). */
export type Exposure =
  { known: true; positions: number; orders: number } | { known: false; reason: string }

/**
 * What the page may claim is open on Delta.
 *
 * @param account the last account read, if any
 * @param failed true when the last read failed outright
 */
export function exposureOf(account: ExchangeAccount | undefined, failed: boolean): Exposure {
  if (account?.error) return { known: false, reason: account.error }
  if (failed || account == null) return { known: false, reason: 'Could not read Delta.' }
  return { known: true, positions: account.positions.length, orders: account.orders.length }
}

/**
 * The account's network in plain words; unknown until Delta has been read.
 *
 * @param account the last account read, if any
 */
export function networkLabel(account: ExchangeAccount | undefined): string {
  if (account == null || account.error) return 'Delta: unknown'
  return account.testnet ? 'TESTNET' : 'REAL MONEY'
}

/** Where things stand after the panic button: CHECKING until Delta is read again. */
export type AfterPanicState = 'CHECKING' | 'FLAT' | 'STILL_OPEN' | 'UNKNOWN'

/**
 * Where things stand after the panic button was pressed. "Nothing open" is only claimed from a
 * clean Delta read taken after the press; a failed read is "unknown", never flat.
 *
 * @param summary what the kill switch reported
 * @param account the latest account read, if any
 * @param failed true when the latest read failed outright
 */
export function afterPanic(
  summary: KillSummary,
  account: ExchangeAccount | undefined,
  failed: boolean,
): { state: AfterPanicState; text: string } {
  if (failed || account?.error) {
    return {
      state: 'UNKNOWN',
      text: 'Could not read Delta to confirm. Check the Delta app before assuming you are out.',
    }
  }
  if (account == null || Date.parse(account.fetchedAt) < Date.parse(summary.killedAt)) {
    return { state: 'CHECKING', text: 'Checking Delta to confirm…' }
  }
  const positions = account.positions.length
  const orders = account.orders.length
  if (positions === 0 && orders === 0) {
    return { state: 'FLAT', text: 'Confirmed: Delta shows no open trades and no waiting orders.' }
  }
  const parts: string[] = []
  if (positions > 0) parts.push(`${positions} ${positions === 1 ? 'trade' : 'trades'}`)
  if (orders > 0) parts.push(`${orders} ${orders === 1 ? 'order' : 'orders'}`)
  return {
    state: 'STILL_OPEN',
    text: `Not out yet: Delta still shows ${parts.join(' and ')} open. Close them in the Delta app.`,
  }
}
