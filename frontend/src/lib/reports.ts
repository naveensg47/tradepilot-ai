import type { EquityPoint, PerformanceReport } from '../api/reportsTypes'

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
  return `${report.trades} ${report.trades === 1 ? 'trade' : 'trades'}, ${verdict} $${per} per trade on average after fees.`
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
