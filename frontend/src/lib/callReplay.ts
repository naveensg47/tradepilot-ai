import type { ChartTimeframe } from '../api/types'
import type { TrackerEvent } from '../api/insightsTypes'
import { bucketStart, type Bar, type ChartMarker } from './candles'

/** Tracker steps after which the call is over and the chart can stop. */
const FINAL_STEPS: ReadonlySet<TrackerEvent['type']> = new Set([
  'STOPPED',
  'TARGET3',
  'EXPIRED',
  'TIMED_OUT',
])

/** Short chart text of each tracker step, shown in the legend on its candle. */
const STEP_TEXT: Readonly<Record<TrackerEvent['type'], string>> = {
  ACTIVATED: 'Entry reached',
  TARGET1: 'Target 1 hit',
  TARGET2: 'Target 2 hit',
  TARGET3: 'Target 3 hit',
  STOPPED: 'Stop hit',
  EXPIRED: 'Entry never reached',
  TIMED_OUT: 'Closed on time limit',
}

/**
 * When the story of a call ends: the time of its final step (stop, last target, expiry, time
 * limit), or null while it is still running.
 *
 * @param events the call's tracker steps
 */
export function callEndTime(events: readonly TrackerEvent[]): number | null {
  const last = [...events].reverse().find((e) => FINAL_STEPS.has(e.type))
  return last ? Date.parse(last.at) / 1000 : null
}

/**
 * The candles that tell one call's story: a few before the decision candle for context, through
 * the end of the call (or the newest candle while it runs), plus a few after. Null when the
 * decision candle is older than the loaded history, so the caller shows no misleading chart.
 *
 * @param bars loaded candles, oldest first
 * @param fromSec open time of the decision candle (Unix seconds)
 * @param toSec when the call ended, or null while it runs
 * @param before candles of context before the decision
 * @param after candles shown after the end
 */
export function callWindow(
  bars: readonly Bar[],
  fromSec: number,
  toSec: number | null,
  before = 30,
  after = 8,
): Bar[] | null {
  if (bars.length === 0 || fromSec < bars[0].time) {
    return null
  }
  const start = bars.findIndex((b) => b.time >= fromSec)
  if (start < 0) {
    return null
  }
  let end = bars.length - 1
  if (toSec != null) {
    const last = bars.findIndex((b) => b.time > toSec)
    end = last < 0 ? bars.length - 1 : Math.min(bars.length - 1, last - 1 + after)
  }
  return bars.slice(Math.max(0, start - before), end + 1)
}

/**
 * One chart marker per tracker step, on the candle where it happened, so the pointer shows
 * "Entry reached at …", "Target 1 hit at …" along the way.
 *
 * @param events the call's tracker steps
 * @param timeframe the chart's candle size
 * @param price formats a price for the text
 */
export function stepMarkers(
  events: readonly TrackerEvent[],
  timeframe: ChartTimeframe,
  price: (value: string) => string,
): ChartMarker[] {
  return events.map((e) => ({
    time: bucketStart(Date.parse(e.at) / 1000, timeframe),
    kind: 'step',
    text: `${STEP_TEXT[e.type]} at ${price(e.price)}`,
  }))
}
