import { formatDay } from './format'
import type { EquityPoint, GroupLine, PerformanceReport } from '../api/reportsTypes'

/**
 * Plain-language helpers for the Reports page (ADR-0055). Pure functions, so the wording and the
 * chart maths are unit-tested.
 */

/** A verdict on the profit factor that an ordinary trader understands. */
export function profitFactorLabel(value: number | null, trades: number): string {
  if (trades === 0) return 'No trades yet'
  if (value == null) return 'No losing trades yet'
  if (value < 1) return 'Losing more than winning'
  if (value < 1.5) return 'Slightly profitable'
  return 'Healthy'
}

/** The streak at the end of the period, in words. */
export function streakLabel(current: number): string {
  if (current === 0) return 'No trades yet'
  const n = Math.abs(current)
  return current > 0
    ? `${n} ${n === 1 ? 'win' : 'wins'} in a row`
    : `${n} ${n === 1 ? 'loss' : 'losses'} in a row`
}

/** One-sentence summary of the period. */
export function headline(report: PerformanceReport): string {
  if (report.trades === 0) return 'No closed trades in this period yet.'
  const verdict = report.expectancy > 0 ? 'made' : 'lost'
  const per = Math.abs(report.expectancy).toFixed(2)
  return `${report.trades} ${report.trades === 1 ? 'trade' : 'trades'}, ${verdict} $${per} per trade on average after ${report.feesUnknown === 0 ? 'fees' : 'recorded fees'}.`
}

/**
 * SVG path for the equity curve, starting from 0 before the first trade.
 *
 * @param points running result after each trade
 * @param width chart width in px
 * @param height chart height in px
 * @returns the path and the y of the zero line
 */
export function equityPath(
  points: readonly EquityPoint[],
  width: number,
  height: number,
): { path: string; zeroY: number } {
  const values = [0, ...points.map((p) => p.cumulativePnl)]
  const min = Math.min(...values)
  const max = Math.max(...values)
  const span = max - min || 1
  const pad = 4
  const y = (v: number) => pad + (height - 2 * pad) * (1 - (v - min) / span)
  const x = (i: number) => (values.length === 1 ? 0 : (i / (values.length - 1)) * width)
  const path = values
    .map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(v).toFixed(1)}`)
    .join(' ')
  return { path, zeroY: y(0) }
}

/** Signed difference from the period high, including the opening zero. */
export function periodDrawdown(points: readonly EquityPoint[]): EquityPoint[] {
  let peak = 0
  const result = []
  for (const point of points) {
    peak = Math.max(peak, point.cumulativePnl)
    result.push({ ...point, cumulativePnl: point.cumulativePnl - peak })
  }
  return result
}

/** Fewer closed trades than this and the report says it is a small sample (R18, U08). */
export const SMALL_REPORT_SAMPLE = 30

/**
 * Where the report's numbers come from and how many trades they rest on, in one plain line (R18,
 * U08 "sample sizes and provenance").
 *
 * @param report the performance report
 */
export function provenanceLine(report: PerformanceReport): string {
  const since = report.since ? ` since ${formatDay(report.since)}` : ''
  return (
    `From ${report.trades} closed trade${report.trades === 1 ? '' : 's'} the autopilot sent to Delta${since}, ` +
    (report.feesUnknown === 0
      ? 'after fees. '
      : report.feesUnknown == null
        ? 'Fee coverage unavailable. '
        : 'Some fees are missing. ') +
    'Open trades count once they close; practice (paper) trades are not in here.'
  )
}

/**
 * A warning when the report rests on too few trades to trust, or null.
 *
 * @param trades closed trades in the period
 */
export function sampleWarning(trades: number): string | null {
  if (trades === 0) return null
  return trades < SMALL_REPORT_SAMPLE
    ? `Small sample: ${trades} trade${trades === 1 ? '' : 's'}. A few wins or losses can swing these numbers a lot.`
    : null
}

/** One step of the fee waterfall. */
export interface FeeStep {
  label: string
  value: number
  kind: 'gross' | 'fees' | 'net'
}

/**
 * The fee waterfall (R18, U08): result before fees, minus fees, equals the result after fees. When
 * some fees are not known, the "before fees" figure only counts the known ones, and the note says so.
 *
 * @param report the performance report
 * @returns the three steps and a note, or null when there are no trades
 */
export function feeWaterfall(
  report: PerformanceReport,
): { steps: FeeStep[]; note: string | null } | null {
  if (report.trades === 0) return null
  const unknown = report.feesUnknown
  return {
    steps: [
      {
        label: unknown === 0 ? 'Before fees' : 'Before recorded fees',
        value: report.netPnl + report.fees,
        kind: 'gross',
      },
      { label: unknown === 0 ? 'Fees paid' : 'Recorded fees', value: -report.fees, kind: 'fees' },
      {
        label: unknown === 0 ? 'After fees' : 'After recorded fees',
        value: report.netPnl,
        kind: 'net',
      },
    ],
    note:
      unknown == null
        ? 'Fee coverage unavailable.'
        : unknown > 0
          ? `Fees of ${unknown} trade${unknown === 1 ? ' are' : 's are'} not known yet, so only the known fees are taken off here.`
          : null,
  }
}

/** Plain names for the two sides of a trade. */
const SIDE_LABELS: Record<string, string> = { LONG: 'Buys', SHORT: 'Sells' }

/** Plain names for the kinds of market the code's classifier records on each read. */
const MARKET_KIND_LABELS: Record<string, string> = {
  TRENDING_UP: 'Trending up',
  TRENDING_DOWN: 'Trending down',
  RANGING: 'Sideways',
  CHAOTIC: 'Choppy',
  UNKNOWN: 'Not recorded',
}

/**
 * The plain name of a side (U08).
 *
 * @param key `LONG` or `SHORT`
 */
export function sideLabel(key: string): string {
  return SIDE_LABELS[key] ?? key
}

/**
 * The plain name of a kind of market (U08); an unknown label is shown as it is.
 *
 * @param key the classifier's label, or `UNKNOWN`
 */
export function marketKindLabel(key: string): string {
  return MARKET_KIND_LABELS[key] ?? key
}

/**
 * Whether a group table adds up to the report: trades, wins and net result. A mismatch means the
 * page shows a warning rather than numbers that do not reconcile.
 *
 * @param lines the group rows
 * @param report the report's totals
 */
export function groupsReconcile(
  lines: readonly GroupLine[],
  report: Pick<PerformanceReport, 'trades' | 'wins' | 'netPnl'>,
): boolean {
  return (
    lines.every(
      (line) => Number.isSafeInteger(line.wins) && line.wins >= 0 && line.wins <= line.trades,
    ) &&
    lines.reduce((sum, line) => sum + line.wins, 0) === report.wins &&
    totalsReconcile(lines, report)
  )
}

/**
 * Whether rows add up to the report's trades and net result. It compares the amounts before they
 * are rounded for display and allows only the noise of adding decimals.
 *
 * @param lines the rows, each with its own key
 * @param report the report's totals
 */
export function totalsReconcile(
  lines: readonly Pick<GroupLine, 'key' | 'trades' | 'netPnl'>[],
  report: Pick<PerformanceReport, 'trades' | 'netPnl'>,
): boolean {
  const keys = new Set<string>()
  let trades = 0,
    net = 0,
    magnitude = 0
  for (const line of lines) {
    if (
      !line.key ||
      keys.has(line.key) ||
      !Number.isSafeInteger(line.trades) ||
      line.trades < 0 ||
      !Number.isFinite(line.netPnl)
    )
      return false
    keys.add(line.key)
    trades += line.trades
    net += line.netPnl
    magnitude += Math.abs(line.netPnl)
  }
  return (
    trades === report.trades &&
    Number.isFinite(report.netPnl) &&
    Number.isFinite(magnitude) &&
    Math.abs(net - report.netPnl) <= Number.EPSILON * Math.max(1, magnitude) * (lines.length + 1)
  )
}
