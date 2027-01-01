import type {
  LiveAnalysis,
  SignalTimeframe,
  StyleRow,
  TargetCheckRow,
  TradingStyle,
} from '../api/signalsTypes'

/** Everyday names of the candle sizes. */
export const TIMEFRAME_LABELS: Readonly<Record<SignalTimeframe, string>> = {
  '5m': '5 minutes',
  '15m': '15 minutes',
  '1h': '1 hour',
  '4h': '4 hours',
}

/** Candle size as an adjective, for example "15-minute candles". */
export const TIMEFRAME_ADJECTIVES: Readonly<Record<SignalTimeframe, string>> = {
  '5m': '5-minute',
  '15m': '15-minute',
  '1h': '1-hour',
  '4h': '4-hour',
}

/** Everyday names of the trading styles (ADR-0029). */
export const STYLE_LABELS: Readonly<Record<TradingStyle, string>> = {
  SCALP: 'Scalp',
  INTRADAY: 'Intraday',
  SWING: 'Swing',
}

/** The trading styles in display order. */
export const STYLES: readonly TradingStyle[] = ['SCALP', 'INTRADAY', 'SWING']

/**
 * What a style means for one instrument, in one short line.
 *
 * @param style the style
 * @param row the instrument (for its Scalp point target)
 */
export function styleHint(style: TradingStyle, row: StyleRow): string {
  switch (style) {
    case 'SCALP':
      if (row.scalpsOff) {
        return 'Reads every 5 minutes, but trades are intraday or swing. No scalps here.'
      }
      return row.scalpTargetPoints != null
        ? `Quick trades, minutes to an hour. Aims for ${points(row.scalpTargetPoints)} points first.`
        : 'Quick trades, minutes to an hour.'
    case 'INTRADAY':
      return 'Trades held a few hours. Targets grow with the stop.'
    case 'SWING':
      return 'Calmer trades held up to a day or two. Fewer, bigger moves.'
  }
}

/** Plain headline of an "Analyse now" verdict. */
export function analysisHeadline(a: LiveAnalysis): string {
  const side = a.direction === 'LONG' ? 'Buy' : a.direction === 'SHORT' ? 'Sell' : null
  switch (a.verdict) {
    case 'TRADE':
      return `${side ?? 'Trade'} now: the autopilot would take this trade.`
    case 'WATCH':
      return side ? `Watch: a ${side.toLowerCase()} idea, held back for now.` : 'Watch for now.'
    case 'STAY_OUT':
      return 'Stay out: nothing worth taking right now.'
  }
}

/** Shown in place of a number that is not known yet. */
const NONE = '-'

/** Formats US dollars with cents, for example "$4.80". */
export function dollars(value: number): string {
  return `$${value.toFixed(2)}`
}

/** Formats points without needless decimals, for example 240 or 4.7. */
export function points(value: number | null): string {
  if (value == null) {
    return NONE
  }
  return Number.isInteger(value) ? String(value) : value.toFixed(1)
}

/** Formats minutes as "45 min" or "2 h 30 min". */
export function duration(minutes: number | null): string {
  if (minutes == null) {
    return NONE
  }
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  if (h === 0) {
    return `${m} min`
  }
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

/** Signed points, for example "+70.3 points" or "-6 points". */
export function signedPoints(value: number | null): string {
  if (value == null) {
    return NONE
  }
  return `${value > 0 ? '+' : ''}${points(value)} points`
}

/**
 * One row of the target check as a plain sentence.
 *
 * @param row the totals
 * @param target the point target that was checked
 */
export function targetSentence(row: TargetCheckRow, target: number): string {
  if (row.setups === 0) {
    return 'No setups to check yet.'
  }
  return (
    `Reached +${points(target)} before the stop in ${row.hitRatePct}% of ${row.setups} setups. ` +
    `Typical stop ${points(row.medianStopPoints)} points away.`
  )
}

/**
 * The candle size whose setups earned the most per trade at this target, if any earned.
 *
 * @param rows one row per candle size
 */
export function bestRow(rows: TargetCheckRow[]): TargetCheckRow | null {
  return (
    rows
      .filter((r) => r.setups > 0 && (r.averageResultPoints ?? 0) > 0)
      .sort((a, b) => (b.averageResultPoints ?? 0) - (a.averageResultPoints ?? 0))[0] ?? null
  )
}
