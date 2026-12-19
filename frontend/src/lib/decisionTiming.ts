import type { DecisionSummary } from '../api/insightsTypes'
type Sample = Pick<DecisionSummary, 'aiLatencyMillis' | 'outcome'>
export function callTime(row: Sample) {
  const ms = row.aiLatencyMillis
  // Legacy database rows with a missing duration can be mapped to zero.
  return ms != null && Number.isSafeInteger(ms) && ms > 0 ? ms : null
}
export const durationText = (ms: number) => (ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(2)} s`)

export function orderDecisions<T extends Sample>(rows: T[], slowest: boolean) {
  return slowest ? [...rows].sort((a, b) => (callTime(b) ?? -1) - (callTime(a) ?? -1)) : rows
}

export function summarizeTiming(rows: Sample[]) {
  const values = rows
    .map(callTime)
    .filter((v): v is number => v !== null)
    .sort((a, b) => a - b)
  const count = values.length
  const mid = Math.floor(count / 2)
  const median = !count ? null : count % 2 ? values[mid] : (values[mid] + values[mid - 1]) / 2
  const p95 = count < 20 ? null : values[Math.ceil(count * 0.95) - 1]
  const skipped = rows.filter((r) => r.outcome === 'SKIPPED' && callTime(r) != null).length
  return { count, median, p95, skipped }
}
