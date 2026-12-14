import type { ExchangePosition } from '../api/autopilotTypes'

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
