import type {
  BacktestExitReason,
  BacktestMetrics,
  BacktestResult,
  BacktestSource,
  BacktestSummary,
  StrategyConfig,
  StrategyOverrides,
} from '../api/backtestTypes'
import { assetName } from './decisions'
import { formatNumber } from './format'

/** Where ideas come from, in everyday words. */
export const SOURCE_LABELS: Readonly<Record<BacktestSource, string>> = {
  CODE_RULES: 'Every trend setup',
  RECORDED_AI: "The AI's past signals",
}

/** What each source means, in one line. */
export const SOURCE_HINTS: Readonly<Record<BacktestSource, string>> = {
  CODE_RULES:
    'Every candle close in a trending market counts as an idea. Covers all stored prices.',
  RECORDED_AI: 'Only the trades the AI actually picked. Covers the time since it started.',
}

/** How a simulated trade ended. */
export const BACKTEST_EXIT_LABELS: Readonly<Record<BacktestExitReason, string>> = {
  STOP_LOSS: 'Stop-loss hit',
  TAKE_PROFIT: 'Take-profit hit',
  BREAK_EVEN: 'Stopped at break-even',
  TRAILING_STOP: 'Trailing stop hit',
  TIME_STOP: 'Target 1 did not come in time',
  EARLY_EXIT: 'Closed early: the trend turned',
  END_OF_TEST: 'Still open when the test ended',
}

/** Why an idea was not taken; unknown reasons show as they are. */
const SKIP_LABELS: Readonly<Record<string, string>> = {
  LOW_REWARD_TO_RISK: 'Not enough room before the next price barrier',
  COUNTER_TREND: 'Against the trend',
  SIZE_TOO_SMALL: 'Too small for the risk budget',
  DAILY_LOSS_LIMIT: 'Daily loss limit reached',
  TRADES_PER_DAY: 'Daily trade limit reached',
  COOLDOWN: 'Break after losses in a row',
  EVENT_BLACKOUT: 'Big news nearby',
  MARKET_CLOSED: 'Real market closed (weekend or holiday)',
  NO_LEVELS: 'Stop-loss could not be placed',
  LOW_CONVICTION: 'AI not sure enough',
  NO_SETUP: 'No setup',
}

/**
 * Why an idea was skipped, in everyday words.
 *
 * @param reason the server's reason code
 */
export function skipLabel(reason: string): string {
  return SKIP_LABELS[reason] ?? reason
}

/**
 * Dollars with a sign, for example "+$1,234.56" or "-$50.00".
 *
 * @param value amount in USD
 */
export function signedDollars(value: number): string {
  const sign = value > 0 ? '+' : value < 0 ? '-' : ''
  return `${sign}$${formatNumber(Math.abs(value))}`
}

/**
 * Dollars without a sign, for example "$10,000.00".
 *
 * @param value amount in USD
 */
export function dollarsPlain(value: number): string {
  return `$${formatNumber(value)}`
}

/**
 * A result in R with a sign, for example "+0.35R"; "-" when unknown.
 *
 * @param value result in R
 */
export function signedR(value: number | null): string {
  if (value == null) {
    return '-'
  }
  return `${value > 0 ? '+' : ''}${formatNumber(value)}R`
}

/**
 * A percentage, for example "46.2%"; "-" when unknown.
 *
 * @param value percent
 */
export function percent(value: number | null): string {
  return value == null ? '-' : `${formatNumber(value, 1)}%`
}

/**
 * The run's result in one plain sentence.
 *
 * @param m the run's metrics
 */
export function verdict(m: BacktestMetrics): string {
  if (m.trades === 0) {
    return 'No trades: every idea was skipped or its entry price never came back.'
  }
  const made = m.netPnl >= 0 ? 'Made' : 'Lost'
  const sign = m.returnPct > 0 ? '+' : ''
  return (
    `${made} ${dollarsPlain(Math.abs(m.netPnl))} (${sign}${formatNumber(m.returnPct, 1)}%) ` +
    `on ${dollarsPlain(m.startingEquity)} over ${m.trades} ${m.trades === 1 ? 'trade' : 'trades'}, ` +
    `after ${dollarsPlain(m.fees)} in fees.`
  )
}

/**
 * How much of the profit before fees went on fees, as a warning sentence; {@code null} when fees
 * are small (under a quarter) or there was no profit before fees.
 *
 * @param m the run's metrics
 */
export function feeWarning(m: BacktestMetrics): string | null {
  const beforeFees = m.netPnl + m.fees
  if (m.fees <= 0) {
    return null
  }
  if (beforeFees <= 0) {
    return `Fees of ${dollarsPlain(m.fees)} made a losing strategy lose more.`
  }
  const share = (m.fees / beforeFees) * 100
  if (share < 25) {
    return null
  }
  return (
    `Fees took ${formatNumber(share, 0)}% of the profit before fees. ` +
    'Smaller candles mean tighter stops, so fees weigh more on each trade.'
  )
}

/**
 * Skipped ideas, most common first.
 *
 * @param result the run's result
 */
export function skippedRows(result: BacktestResult): { label: string; count: number }[] {
  return Object.entries(result.skipped)
    .map(([reason, count]) => ({ label: skipLabel(reason), count }))
    .sort((a, b) => b.count - a.count)
}

/**
 * Exits by reason, most common first.
 *
 * @param m the run's metrics
 */
export function exitRows(m: BacktestMetrics): { label: string; count: number }[] {
  return (Object.entries(m.exitReasons) as [BacktestExitReason, number][])
    .map(([reason, count]) => ({ label: BACKTEST_EXIT_LABELS[reason] ?? reason, count }))
    .sort((a, b) => b.count - a.count)
}

/**
 * Whole days between two instants, at least 1.
 *
 * @param from ISO start
 * @param to ISO end
 */
export function daysBetween(from: string, to: string): number {
  return Math.max(1, Math.round((Date.parse(to) - Date.parse(from)) / 86_400_000))
}

/** Everyday names of the candle sizes the server sends. */
const SIZE_NAMES: Readonly<Record<string, string>> = {
  '15m': '15-minute',
  '1h': '1-hour',
  '4h': '4-hour',
}

/**
 * A run's title, for example "Bitcoin · 15-minute candles · 90 days".
 *
 * @param s the run
 */
export function runTitle(s: BacktestSummary): string {
  const size = SIZE_NAMES[s.timeframe] ?? s.timeframe
  return `${assetName(s.symbol)} · ${size} candles · ${daysBetween(s.from, s.to)} days`
}

/** The "what if" fields as typed in the form; empty means "keep the live value". */
export interface WhatIfFields {
  riskPct: string
  trailAtrMultiple: string
  partialPct: string
  timeStopBars: string
  maxTradesPerDay: string
  dailyLossPct: string
}

/** A form with every field empty. */
export const EMPTY_WHAT_IF: WhatIfFields = {
  riskPct: '',
  trailAtrMultiple: '',
  partialPct: '',
  timeStopBars: '',
  maxTradesPerDay: '',
  dailyLossPct: '',
}

/**
 * Turns the typed fields into overrides; {@code undefined} when nothing changes. The share taken
 * at target 1 is typed in percent and sent as a fraction.
 *
 * @param f the fields
 * @throws Error naming the first field that is not a number
 */
export function toOverrides(f: WhatIfFields): StrategyOverrides | undefined {
  const num = (text: string, name: string): number | null => {
    if (text.trim() === '') {
      return null
    }
    const value = Number(text)
    if (!Number.isFinite(value)) {
      throw new Error(`${name} must be a number.`)
    }
    return value
  }
  const partial = num(f.partialPct, 'Share taken at target 1')
  const o: StrategyOverrides = {
    riskPct: num(f.riskPct, 'Risk per trade'),
    trailAtrMultiple: num(f.trailAtrMultiple, 'Trailing stop distance'),
    partialFraction: partial == null ? null : partial / 100,
    timeStopBars: num(f.timeStopBars, 'Candles to reach target 1'),
    maxTradesPerDay: num(f.maxTradesPerDay, 'Trades per day'),
    dailyLossPct: num(f.dailyLossPct, 'Daily loss limit'),
  }
  return Object.values(o).some((v) => v != null) ? o : undefined
}

/**
 * The live value each "what if" field starts from, shown as its placeholder.
 *
 * @param c the live rules
 */
export function liveHints(c: StrategyConfig): WhatIfFields {
  return {
    riskPct: String(c.riskPct),
    trailAtrMultiple: String(c.trailAtrMultiple),
    partialPct: String(Math.round(c.partialFraction * 100)),
    timeStopBars: String(c.timeStopBars),
    maxTradesPerDay: String(c.maxTradesPerDay),
    dailyLossPct: String(c.dailyLossPct),
  }
}

/**
 * The rules a run used, as label and value pairs for the details list.
 *
 * @param c the rules
 */
export function ruleRows(c: StrategyConfig): { label: string; value: string }[] {
  return [
    { label: 'Risk per trade', value: `${c.riskPct}% of the balance` },
    { label: 'Smallest room to the next barrier', value: `${c.minRewardToRisk} × the risk` },
    { label: 'Taken off at target 1', value: `${Math.round(c.partialFraction * 100)}%` },
    {
      label: 'Trailing stop',
      value: `${c.trailAtrMultiple} × average range behind the best price`,
    },
    { label: 'Candles to reach target 1', value: String(c.timeStopBars) },
    { label: 'Daily loss limit', value: `${c.dailyLossPct}%` },
    { label: 'Trades per day', value: String(c.maxTradesPerDay) },
    {
      label: 'Break after losses',
      value: `${c.cooldownMinutes} min after ${c.lossStreak} in a row`,
    },
    { label: 'AI prompt', value: c.promptVersion },
  ]
}
