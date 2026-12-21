import type { CandleBar, ChartTimeframe } from '../api/types'

/**
 * Candle maths for the chart. Pure functions, so they are easy to test and React can call them
 * freely. Values become floats here: they are for drawing only, never for trading decisions,
 * which stay in Java BigDecimal on the backend.
 */

/** A candle with numeric values, ready for the chart. Time is Unix seconds of the open. */
export interface Bar {
  time: number
  open: number
  high: number
  low: number
  close: number
  volume: number
}

/** One point of an indicator line. */
export interface LinePoint {
  time: number
  value: number
}

/** Length of each chart timeframe in seconds. */
export const TIMEFRAME_SECONDS: Readonly<Record<ChartTimeframe, number>> = {
  '1m': 60,
  '3m': 180,
  '5m': 300,
  '15m': 900,
  '1h': 3600,
  '4h': 14_400,
  '1d': 86_400,
}

/**
 * Converts candles from the API (decimal strings) into numeric bars, dropping any malformed one.
 *
 * @param candles candles oldest first
 */
export function toBars(candles: readonly CandleBar[]): Bar[] {
  return candles
    .map((c) => ({
      time: c.time,
      open: Number(c.open),
      high: Number(c.high),
      low: Number(c.low),
      close: Number(c.close),
      volume: Number(c.volume),
    }))
    .filter((b) => [b.open, b.high, b.low, b.close].every(Number.isFinite))
}

/**
 * Start of the candle that contains a moment: 10:47 on a 1h chart belongs to the 10:00 candle.
 * Delta aligns every candle, daily ones included, to UTC.
 *
 * @param timeSeconds Unix seconds
 * @param timeframe candle size
 */
export function bucketStart(timeSeconds: number, timeframe: ChartTimeframe): number {
  const size = TIMEFRAME_SECONDS[timeframe]
  return Math.floor(timeSeconds / size) * size
}

/**
 * Folds a live price into the bars, so the newest candle moves with the market between refreshes.
 *
 * - A tick inside the newest candle stretches its high or low and sets its close.
 * - A tick after it starts a new candle that opens at the previous close, so there is no gap.
 * - A tick older than the newest candle is ignored.
 *
 * Volume of the live candle is unknown until the backend returns it, so it is not changed.
 *
 * @param bars bars oldest first; not modified
 * @param price last traded price
 * @param timeSeconds time of the tick
 * @param timeframe candle size of the chart
 * @returns a new array, or the same one when nothing changed
 */
export function applyTick(
  bars: readonly Bar[],
  price: number,
  timeSeconds: number,
  timeframe: ChartTimeframe,
): readonly Bar[] {
  const last = bars.at(-1)
  if (!last || !Number.isFinite(price)) {
    return bars
  }
  const bucket = bucketStart(timeSeconds, timeframe)
  if (bucket < last.time) {
    return bars
  }
  if (bucket === last.time) {
    if (price === last.close && price <= last.high && price >= last.low) {
      return bars
    }
    const updated = {
      ...last,
      high: Math.max(last.high, price),
      low: Math.min(last.low, price),
      close: price,
    }
    return [...bars.slice(0, -1), updated]
  }
  const open = last.close
  return [
    ...bars,
    {
      time: bucket,
      open,
      high: Math.max(open, price),
      low: Math.min(open, price),
      close: price,
      volume: 0,
    },
  ]
}

/**
 * Exponential moving average of the closes, the same formula ta4j uses on the backend: the first
 * value is the simple average of the first `period` closes, then each value moves towards the new
 * close by 2 / (period + 1). Points start once `period` bars exist.
 *
 * @param bars bars oldest first
 * @param period number of bars, for example 20
 */
export function ema(bars: readonly Bar[], period: number): LinePoint[] {
  if (period < 1 || bars.length < period) {
    return []
  }
  const k = 2 / (period + 1)
  let value = bars.slice(0, period).reduce((sum, b) => sum + b.close, 0) / period
  const points: LinePoint[] = [{ time: bars[period - 1].time, value }]
  for (let i = period; i < bars.length; i++) {
    value = bars[i].close * k + value * (1 - k)
    points.push({ time: bars[i].time, value })
  }
  return points
}

/** Small candle sizes for timing an entry (R18, U03). */
export const ENTRY_TIMEFRAMES: readonly ChartTimeframe[] = ['1m', '3m', '5m']

/** Bigger candle sizes for the context around a trade (R18, U03). */
export const CONTEXT_TIMEFRAMES: readonly ChartTimeframe[] = ['15m', '1h', '4h', '1d']

/** Timeframes offered on charts, in order. */
export const CHART_TIMEFRAMES: readonly ChartTimeframe[] = [
  ...ENTRY_TIMEFRAMES,
  ...CONTEXT_TIMEFRAMES,
]

/**
 * Whether a bar is still forming at a moment: its candle has not closed yet, so its high, low and
 * close can still change (U03 asks for incomplete bars to be marked).
 *
 * @param bar the bar
 * @param timeframe its size
 * @param nowSeconds the moment, Unix seconds
 */
export function isForming(bar: Pick<Bar, 'time'>, timeframe: ChartTimeframe, nowSeconds: number) {
  return bar.time + TIMEFRAME_SECONDS[timeframe] > nowSeconds
}

/** EMA periods the chart can draw, with their colours. Same periods the backend analyses. */
export const EMA_LINES = [
  { period: 20, color: '#fbbf24' },
  { period: 50, color: '#a78bfa' },
  { period: 200, color: '#f472b6' },
] as const

/** A marker drawn on a candle, for example an AI decision. */
export interface ChartMarker {
  /** Open time (Unix seconds) of the candle to mark. */
  time: number
  /**
   * A decision, a note from the trade manager on an open trade (ADR-0033, text drawn on the chart),
   * or a step of a past call (text only in the legend on hover).
   */
  kind: 'long' | 'short' | 'skip' | 'note' | 'step'
  text: string
}

/**
 * A horizontal price line, for example the stop of a signal.
 *
 * - entry, stop, target: a trade's own lines (solid entry, dashed stop and targets).
 * - key: a key level such as yesterday's high (thin dotted grey).
 * - readyLong, readyShort: a trade the AI is waiting to enter (dashed green or red).
 */
export interface ChartLevel {
  price: number
  title: string
  kind: 'entry' | 'stop' | 'target' | 'key' | 'readyLong' | 'readyShort' | 'mine'
  /** Text shown when the pointer rests on the line, for example the AI's reason. */
  note?: string
}

/**
 * A trade plan shaded on the chart (ADR-0029): red from entry to stop, green from entry to the
 * targets, from the analysed candle to the right edge.
 */
export interface PlanZone {
  /** Unix seconds of the candle the plan starts at. */
  from: number
  entry: number
  stop: number
  target1: number
  /** The farthest target (the take-profit order on Delta). */
  lastTarget: number
}

/**
 * True when the new bars differ from the drawn ones only in the newest bar (a live tick changed it,
 * or started the next one). {@link applyTick} keeps every older bar object as it was, so identity
 * is enough to tell.
 */
export function isLiveUpdate(previous: readonly Bar[], next: readonly Bar[]): boolean {
  const added = next.length - previous.length
  if (previous.length === 0 || (added !== 0 && added !== 1)) {
    return false
  }
  const unchangedUpTo = added === 0 ? previous.length - 1 : previous.length
  for (let i = Math.max(0, unchangedUpTo - 3); i < unchangedUpTo; i++) {
    if (next[i] !== previous[i]) {
      return false
    }
  }
  return next[0] === previous[0]
}
