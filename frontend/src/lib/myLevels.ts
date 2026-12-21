import type { UserLevel } from '../api/levelsApi'
import type { ChartLevel } from './candles'
import { tickDecimals } from './format'

/**
 * Rounds a price picked on the chart to the instrument's tick, as a string with the tick's
 * decimals, so the level sits exactly on a tradable price (ADR-0111).
 *
 * @param price the price under the pointer
 * @param tickSize the instrument's tick, for example "0.5"; without it two decimals are kept
 */
export function snapToTick(price: number, tickSize?: string): string {
  const tick = Number(tickSize)
  if (!tickSize || !Number.isFinite(tick) || tick <= 0) {
    return price.toFixed(2)
  }
  const decimals = tickDecimals(tickSize)
  return (Math.round(price / tick) * tick).toFixed(decimals)
}

/**
 * Your levels as chart lines (ADR-0111): amber dashes titled "Your level", with a note that says
 * what the line does when the pointer rests on it.
 *
 * @param levels the levels on this instrument
 */
export function myLevelLines(levels: readonly UserLevel[]): ChartLevel[] {
  return levels.map((l) => ({
    price: Number(l.price),
    kind: 'mine',
    title: l.note ? `Your level · ${l.note}` : 'Your level',
    note: 'You drew this. Telegram pings you when price reaches it, and the AI reads it as your level.',
  }))
}
