import type {
  CandidateResult,
  SearchWindow,
  SetupFamily,
  SliceStats,
  TradingStyle,
  Verdict,
} from '../api/researchTypes'
import { formatNumber } from './format'

/** Trading styles in everyday words. */
export const STYLE_LABELS: Readonly<Record<TradingStyle, string>> = {
  SCALP: 'Scalp',
  INTRADAY: 'Intraday',
  SWING: 'Swing',
}

/** How long each style holds a trade. */
export const STYLE_HINTS: Readonly<Record<TradingStyle, string>> = {
  SCALP: 'Minutes. Small fixed targets.',
  INTRADAY: 'A few hours. Closed within the day.',
  SWING: 'A day or more. Wide stop and target.',
}

/** Setup families in everyday words. */
export const FAMILY_LABELS: Readonly<Record<SetupFamily, string>> = {
  TREND_PULLBACK: 'Buy the dip in a trend',
  BREAKOUT: 'Breakout',
  EMA_CROSS: 'Trend turn',
  MEAN_REVERSION: 'Bounce from an extreme',
}

/** Verdicts in everyday words. */
export const VERDICT_LABELS: Readonly<Record<Verdict, string>> = {
  HELD_UP: 'Held up on new data',
  PROMISING: 'Promising, too few trades yet',
  FAILED: 'Did not hold up',
}

/** Tailwind classes of each verdict badge. */
export const VERDICT_CLASS: Readonly<Record<Verdict, string>> = {
  HELD_UP: 'bg-emerald-500/15 text-emerald-300 ring-emerald-500/40',
  PROMISING: 'bg-amber-500/15 text-amber-300 ring-amber-500/40',
  FAILED: 'bg-rose-500/15 text-rose-300 ring-rose-500/40',
}

/** Candle sizes as adjectives, for example "15-minute". */
const CANDLE_WORDS: Readonly<Record<string, string>> = {
  '5m': '5-minute',
  '15m': '15-minute',
  '1h': '1-hour',
  '4h': '4-hour',
}

/** Minutes per candle size, for the time-stop sentence. */
const CANDLE_MINUTES: Readonly<Record<string, number>> = { '5m': 5, '15m': 15, '1h': 60, '4h': 240 }

/**
 * A candle size as an adjective, for example "15-minute".
 *
 * @param timeframe code such as {@code 15m}
 */
export function candleWord(timeframe: string): string {
  return CANDLE_WORDS[timeframe] ?? timeframe
}

/**
 * A duration in minutes as "45 minutes", "3 hours" or "2.5 days".
 *
 * @param minutes length in minutes
 */
export function durationWords(minutes: number): string {
  if (minutes < 60) {
    return `${minutes} minutes`
  }
  if (minutes < 48 * 60) {
    const hours = minutes / 60
    return `${formatNumber(hours, Number.isInteger(hours) ? 0 : 1)} ${hours === 1 ? 'hour' : 'hours'}`
  }
  const days = minutes / 1440
  return `${formatNumber(days, Number.isInteger(days) ? 0 : 1)} days`
}

/**
 * When the strategy enters, in one sentence.
 *
 * @param c the strategy
 */
export function entryRule(c: Pick<CandidateResult, 'family' | 'params' | 'timeframe'>): string {
  const candles = `${candleWord(c.timeframe)} candles`
  const p = c.params
  switch (c.family) {
    case 'TREND_PULLBACK':
      return (
        `In an uptrend on ${candles}, buys when price dips to the ${p.fast}-candle average and ` +
        'closes back above it. Sells the same way in a downtrend.'
      )
    case 'BREAKOUT':
      return (
        `Buys when a ${candleWord(c.timeframe)} candle closes above the highest price of the last ` +
        `${p.lookback} candles, in an uptrend. Sells breaks below the lowest price in a downtrend.`
      )
    case 'EMA_CROSS':
      return (
        `Buys when the ${p.fast}-candle average crosses above the ${p.slow}-candle average on ` +
        `${candles}. Sells when it crosses below.`
      )
    case 'MEAN_REVERSION':
      return (
        `Buys when price recovers from being oversold on ${candles}, and sells when it turns ` +
        'down from being overbought.'
      )
  }
}

/**
 * How the strategy exits, in one sentence.
 *
 * @param c the strategy
 */
export function exitRule(
  c: Pick<
    CandidateResult,
    'stopPoints' | 'targetPoints' | 'breakEvenAtR' | 'timeStopBars' | 'timeframe'
  >,
): string {
  const parts = [`Stop-loss ${points(c.stopPoints)}, take-profit ${points(c.targetPoints)}.`]
  if (c.breakEvenAtR > 0) {
    parts.push(`Stop moves to the entry once the trade is ${points(c.stopPoints)} in profit.`)
  }
  const minutes = (CANDLE_MINUTES[c.timeframe] ?? 0) * c.timeStopBars
  if (minutes > 0) {
    parts.push(`Closes after ${durationWords(minutes)} if neither is hit.`)
  }
  return parts.join(' ')
}

/**
 * Price points, for example "200 points".
 *
 * @param value points
 */
export function points(value: number): string {
  return `${formatNumber(value, Number.isInteger(value) ? 0 : 1)} points`
}

/**
 * Whole months between two times, at least 1.
 *
 * @param from ISO time
 * @param to ISO time
 */
export function monthsBetween(from: string, to: string): number {
  return Math.max(1, Math.round((Date.parse(to) - Date.parse(from)) / (30.44 * 86_400_000)))
}

/**
 * The result on one stretch of months, in one sentence for a trader.
 *
 * @param s results
 * @param riskPct risk per trade, percent
 */
export function sliceSentence(s: SliceStats, riskPct: number): string {
  if (s.trades === 0) {
    return 'No trades.'
  }
  const sign = s.returnPct > 0 ? '+' : s.returnPct < 0 ? '-' : ''
  return (
    `${s.trades} ${s.trades === 1 ? 'trade' : 'trades'}, won ${formatNumber(s.winRatePct, 0)}%, ` +
    `${sign}${formatNumber(Math.abs(s.returnPct), 1)}% on the balance at ${formatNumber(riskPct, 1)}% ` +
    'risk per trade, after fees.'
  )
}

/**
 * The headline of a strategy: what it did on the months it never saw.
 *
 * @param c the strategy
 * @param w its instrument's window
 */
export function unseenHeadline(c: CandidateResult, w: SearchWindow | undefined): string {
  const months = w ? monthsBetween(w.split, w.to) : null
  const where = months
    ? `On the last ${months} months, which it never saw`
    : 'On months it never saw'
  if (c.unseen.trades === 0) {
    return `${where}: no trades.`
  }
  const sign = c.unseen.totalR > 0 ? '+' : ''
  return (
    `${where}: ${c.unseen.trades} trades, won ${formatNumber(c.unseen.winRatePct, 0)}%, ` +
    `${sign}${formatNumber(c.unseen.totalR, 1)}R after fees.`
  )
}

/**
 * A result in R with a sign, for example "+0.35R".
 *
 * @param value R
 */
export function signedRValue(value: number): string {
  return `${value > 0 ? '+' : ''}${formatNumber(value, 2)}R`
}

/**
 * Trades per week over a stretch.
 *
 * @param trades trade count
 * @param from ISO start
 * @param to ISO end
 */
export function tradesPerWeek(trades: number, from: string, to: string): string {
  const weeks = Math.max(1, (Date.parse(to) - Date.parse(from)) / (7 * 86_400_000))
  return formatNumber(trades / weeks, 1)
}

/**
 * Candidates grouped by instrument and then style, keeping their order.
 *
 * @param candidates search results, best first within each style
 */
export function groupCandidates(
  candidates: CandidateResult[],
): Array<{ symbol: string; styles: Array<{ style: TradingStyle; items: CandidateResult[] }> }> {
  const groups: Array<{
    symbol: string
    styles: Array<{ style: TradingStyle; items: CandidateResult[] }>
  }> = []
  for (const c of candidates) {
    let g = groups.find((x) => x.symbol === c.symbol)
    if (!g) {
      g = { symbol: c.symbol, styles: [] }
      groups.push(g)
    }
    let s = g.styles.find((x) => x.style === c.style)
    if (!s) {
      s = { style: c.style, items: [] }
      g.styles.push(s)
    }
    s.items.push(c)
  }
  return groups
}
