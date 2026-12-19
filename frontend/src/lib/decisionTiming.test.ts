import { it, expect } from 'vitest'
import { summarizeTiming, orderDecisions } from './decisionTiming'
const sample = (aiLatencyMillis?: number | null) => ({
  aiLatencyMillis,
  outcome: 'SKIPPED' as const,
})
it('keeps missing or ambiguous durations out of the latency distribution', () => {
  expect(
    summarizeTiming([
      sample(),
      sample(null),
      sample(0),
      sample(-5),
      sample(Infinity),
      sample(20),
      { outcome: 'SIGNAL', aiLatencyMillis: 100 },
    ]),
  ).toEqual({ count: 2, skipped: 1, median: 60, p95: null })
})
it('uses nearest-rank p95 with at least 20 timings', () => {
  const rows = Array.from({ length: 20 }, (_, i) => sample(i + 1))
  expect(summarizeTiming(rows)).toMatchObject({ median: 10.5, p95: 19 })
  expect(summarizeTiming(rows.slice(1))).toMatchObject({ median: 11, p95: null })
})
it('preserves original order on ties and never mutates the query cache', () => {
  const rows = [sample(), sample(12), sample(12), sample(80)]
  const sorted = orderDecisions(rows, true)
  expect(sorted[1]).toBe(rows[1])
  expect(sorted.map((r) => r.aiLatencyMillis)).toEqual([80, 12, 12, undefined])
  expect(orderDecisions(rows, false)[0].aiLatencyMillis).toBeUndefined()
})
