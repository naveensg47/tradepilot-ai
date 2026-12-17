import type { AfterNewsRelease, AfterNewsSetup } from '../api/afterNewsTypes'
import { clockTime, dayAndTime } from './openingBell'

/**
 * Plain words for the after-the-news card (ADR-0078): where each big news release stands and what
 * price did after its first 5 minute spike. Pure functions so the wording is tested without
 * rendering.
 */

/** Badge text per phase. */
export const PHASE_LABEL: Readonly<Record<AfterNewsRelease['phase'], string>> = {
  WAITING: 'Coming up',
  SPIKE: 'News out now',
  WATCHING: 'Watching',
  DONE: 'Done',
}

/**
 * One line on where a release stands.
 *
 * @param r the release
 * @param price formats a price
 * @param now the time now
 */
export function releaseStatusLine(
  r: AfterNewsRelease,
  price: (value: number) => string,
  now: Date = new Date(),
): string {
  switch (r.phase) {
    case 'WAITING':
      return `Out at ${dayAndTime(r.releasedAt, now)}. The autopilot stays out around it, then watches the first 5-minute candle.`
    case 'SPIKE':
      return `Out now. The first 5-minute candle closes at ${clockTime(r.spikeEndsAt)}.`
    case 'WATCHING':
      return r.moved === false
        ? `${spikeText(r, price)}: too small to trade after. Nothing to do.`
        : `${spikeText(r, price)}. Watching for the move to carry on or reverse until ${clockTime(r.windowEndsAt)}.`
    case 'DONE':
      if (r.moved === false) {
        return `${spikeText(r, price)}: too small to trade after.`
      }
      return r.setups.length > 0
        ? `${spikeText(r, price)}. Done.`
        : `${spikeText(r, price)}. No clean follow-through or reversal.`
  }
}

/**
 * When the trader's own pause after big news lets the first trade in, or an empty string when it
 * no longer matters (the window has ended or the spike was too small).
 *
 * @param r the release
 * @param pauseMinutes the trader's pause after big news
 * @param now the time now
 */
export function pauseLine(
  r: AfterNewsRelease,
  pauseMinutes: number,
  now: Date = new Date(),
): string {
  if (r.phase === 'DONE' || r.moved === false) {
    return ''
  }
  if (new Date(r.tradesFrom) <= now) {
    return 'Your pause after big news has ended: a trade can start now.'
  }
  return `Your pause after big news is ${pauseMinutes} minutes, so the first trade can start at ${clockTime(r.tradesFrom)}.`
}

/** "Spike 2649 to 2662 (13 points)", or "Spike not available" when its candle is missing. */
function spikeText(r: AfterNewsRelease, price: (value: number) => string): string {
  if (r.spikeHigh == null || r.spikeLow == null) {
    return 'Spike not available'
  }
  const size = Math.round((r.spikeHigh - r.spikeLow) * 100) / 100
  return `Spike ${price(r.spikeLow)} to ${price(r.spikeHigh)} (${size} points)`
}

/**
 * One line on a setup, for example "13:45 Move carried on up spotted: a buy near 2665 (stop 2654.7,
 * target 2675.3) was suggested to the AI". The AI still decides, so the line never says a trade
 * was taken.
 *
 * @param s the setup
 * @param price formats a price
 */
export function setupLine(s: AfterNewsSetup, price: (value: number) => string): string {
  const side = s.direction === 'LONG' ? 'buy' : 'sell'
  return `${clockTime(s.at)} ${s.headline} spotted: a ${side} near ${price(s.entry)} (stop ${price(s.stop)}, target ${price(s.target1)}) was suggested to the AI`
}
