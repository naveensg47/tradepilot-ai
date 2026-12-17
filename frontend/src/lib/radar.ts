import type { MarketRadar, RadarSetup } from '../api/types'

/** Plain names of the price action setups. */
const KIND_NAMES: Record<RadarSetup['kind'], string> = {
  LIQUIDITY_SWEEP: 'Stop sweep',
  BREAK_RETEST: 'Break and retest',
  MOMENTUM_BREAK: 'Momentum break',
  TREND_CONTINUATION: 'Trend pullback',
}

/** A setup in a few words, side first, for example "Buy · Stop sweep". */
export function setupTitle(setup: RadarSetup): string {
  return `${setup.direction === 'LONG' ? 'Buy' : 'Sell'} · ${KIND_NAMES[setup.kind] ?? setup.kind}`
}

/** The sizes that show a setup, for example "seen on 1m and 3m". */
export function framesLine(timeframes: string[]): string {
  if (timeframes.length === 0) return ''
  if (timeframes.length === 1) return `seen on ${timeframes[0]}`
  return `seen on ${timeframes.slice(0, -1).join(', ')} and ${timeframes[timeframes.length - 1]}`
}

/**
 * One line on how far the radar can be trusted right now: complete, missing context, or sizes
 * that disagree. Never colour alone: the words carry the meaning.
 */
export function trustLine(radar: MarketRadar): string {
  const unread = radar.frames.filter((f) => !f.readable).map((f) => f.timeframe)
  if (unread.length > 0) {
    return `Not enough data to read ${unread.join(', ')}; see the notes below.`
  }
  if (!radar.complete) return 'Some candles are missing; see the notes below.'
  if (radar.mixed) return 'The sizes disagree: one shows a buy, another a sell.'
  return 'All three sizes read from closed candles only.'
}

/** Seconds since the reading was worked out, never negative. */
export function ageSeconds(at: string, nowMillis: number): number {
  const t = Date.parse(at)
  if (Number.isNaN(t)) return 0
  return Math.max(0, Math.round((nowMillis - t) / 1000))
}
