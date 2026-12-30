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
 * When the AI budget starts again, in the trader's own zone, for example "05:30" in India. The server
 * counts AI spending by the UTC day, while trades and losses are counted from local midnight.
 */
export function aiDayStart(now: Date = new Date()): string {
  return clockTime(
    new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate())).toISOString(),
  )
}

/** {@code true} when the time falls on the trader's own calendar day of {@code now}. */
export function isToday(iso: string, now: Date = new Date()): boolean {
  return new Date(iso).toDateString() === now.toDateString()
}

/** "13:30" today, or "Mon 13:30" on another day, in the trader's own zone. */
export function dayAndTime(iso: string, now: Date = new Date()): string {
  if (isToday(iso, now)) {
    return clockTime(iso)
  }
  const day = new Date(iso).toLocaleDateString([], { weekday: 'short' })
  return `${day} ${clockTime(iso)}`
}

/** Badge text for an open that has not started: "Later today" or "Next open" (another day). */
export function waitingLabel(open: OpeningBellOpen, now: Date = new Date()): string {
  return isToday(open.opensAt, now) ? 'Later today' : 'Next open'
}

/**
 * One line on where an open stands.
 *
 * @param open the open
 * @param price formats a price
 */
export function openStatusLine(
  open: OpeningBellOpen,
  price: (value: number) => string,
  now: Date = new Date(),
): string {
  switch (open.phase) {
    case 'WAITING':
      return `Opens at ${dayAndTime(open.opensAt, now)}. The first 15 minutes set the range.`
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
 * One line on a setup, for example "13:50 Breakout up spotted: a buy near 2663 (stop 2655, target
 * 2670) was suggested to the AI". Spotting it only asks for an AI read when today's AI budget
 * allows, and the AI still decides, so the line never says the AI was asked or a trade was taken.
 *
 * @param s the setup
 * @param price formats a price
 */
export function setupLine(s: OpeningBellSetup, price: (value: number) => string): string {
  const side = s.direction === 'LONG' ? 'buy' : 'sell'
  return `${clockTime(s.at)} ${s.headline} spotted: a ${side} near ${price(s.entry)} (stop ${price(s.stop)}, target ${price(s.target1)}) was suggested to the AI`
}
