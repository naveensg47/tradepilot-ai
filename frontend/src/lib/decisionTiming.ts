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

type Read = Pick<
  DecisionSummary,
  | 'symbol'
  | 'id'
  | 'timeframe'
  | 'skipReason'
  | 'candleOpenTime'
  | 'decidedAt'
  | 'outcome'
  | 'aiLatencyMillis'
  | 'regime'
>

// Exact adjacent bars only. A repeated reason is a lead for review, not proof of duplication.
export function readDelays(rows: Read[]) {
  const seen = new Map<string, Read | null>()
  const delays: number[] = []
  const interval = 300000
  for (const d of rows) {
    if (d.timeframe !== '5m') continue
    const open = Date.parse(d.candleOpenTime)
    const elapsed = Date.parse(d.decidedAt) - open - interval
    if (!Number.isFinite(elapsed) || elapsed < 0 || open % interval !== 0) continue
    const key = d.symbol + '/' + open
    seen.set(key, seen.has(key) ? null : d)
    if (callTime(d) != null) delays.push(elapsed)
  }
  const repeats = new Map<string, { count: number; ms: number }>()
  for (const d of seen.values()) {
    if (
      !d?.skipReason ||
      d.skipReason === 'AI_UNAVAILABLE' ||
      d.outcome !== 'SKIPPED' ||
      !callTime(d)
    )
      continue
    const prev = seen.get(d.symbol + '/' + (Date.parse(d.candleOpenTime) - interval))
    if (
      !prev ||
      prev.id === d.id ||
      !callTime(prev) ||
      prev.outcome !== 'SKIPPED' ||
      prev.skipReason !== d.skipReason ||
      prev.regime !== d.regime
    )
      continue
    const key = d.symbol + ' · ' + d.skipReason.replaceAll('_', ' ').toLowerCase()
    const group = repeats.get(key) ?? { count: 0, ms: 0 }
    group.count++
    group.ms += callTime(d)!
    repeats.set(key, group)
  }
  return {
    timed: delays.length,
    nextBar: delays.filter((t) => t >= interval).length,
    repeats: [...repeats].sort((a, b) => b[1].ms - a[1].ms),
  }
}
