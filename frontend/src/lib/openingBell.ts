import type { OpeningBellOpen, OpeningBellSetup } from '../api/autopilotTypes'

/**
 * Plain words for the opening-bell card (ADR-0074): where each London and New York open stands
 * today. Pure functions so the wording is tested without rendering.
 */

/** A clock time in the trader's own zone, for example "13:30". */
export function clockTime(iso: string): string {
  return new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false })
}

/**
 * One line on where an open stands.
 *
 * @param open the open
 * @param price formats a price
 */
export function openStatusLine(open: OpeningBellOpen, price: (value: number) => string): string {
  switch (open.phase) {
    case 'WAITING':
      return `Opens at ${clockTime(open.opensAt)}. The first 15 minutes set the range.`
    case 'MARKING_RANGE':
      return `Open now. Marking the range until ${clockTime(open.rangeEndsAt)}.`
    case 'WATCHING':
      return `${rangeText(open, price)}. Watching for a breakout or fake-out until ${clockTime(open.windowEndsAt)}.`
    case 'DONE':
      return open.setups.length > 0
        ? `${rangeText(open, price)}. Done for today.`
        : `${rangeText(open, price)}. No clean breakout or fake-out today.`
  }
}

/** "Range 2650 to 2660 (10 points)", or "Range not available" when a candle was missing. */
function rangeText(open: OpeningBellOpen, price: (value: number) => string): string {
  if (open.rangeHigh == null || open.rangeLow == null) {
    return 'Range not available'
  }
  const height = Math.round((open.rangeHigh - open.rangeLow) * 100) / 100
  return `Range ${price(open.rangeLow)} to ${price(open.rangeHigh)} (${height} points)`
}

/**
 * One line on a setup, for example "13:50 Breakout up: the AI was asked about a buy near 2663 (stop 2655, target 2670)".
 *
 * @param s the setup
 * @param price formats a price
 */
export function setupLine(s: OpeningBellSetup, price: (value: number) => string): string {
  const side = s.direction === 'LONG' ? 'buy' : 'sell'
  return `${clockTime(s.at)} ${s.headline}: the AI was asked about a ${side} near ${price(s.entry)} (stop ${price(s.stop)}, target ${price(s.target1)})`
}
