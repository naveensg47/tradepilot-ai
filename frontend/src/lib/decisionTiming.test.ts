import { it, expect } from 'vitest'
import { summarizeTiming, orderDecisions, readDelays } from './decisionTiming'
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

it('isolates adjacent repeats and distinguishes close delay from AI time', () => {
  const bar = (i: number) => ({
    ...sample(300),
    symbol: 'BTCUSD',
    id: i,
    timeframe: '5m',
    skipReason: 'WAIT',
    regime: 'RANGING' as const,
    candleOpenTime: new Date(i * 300000).toISOString(),
    decidedAt: new Date((i + 2) * 300000).toISOString(),
  })
  expect(readDelays([bar(1), bar(0), bar(3), { ...bar(2), symbol: 'XAUTUSD' }])).toEqual({
    timed: 4,
    nextBar: 4,
    repeats: [['BTCUSD · wait', { count: 1, ms: 300 }]],
  })
  expect(
    readDelays([0, 1].map((i) => ({ ...bar(i), skipReason: 'AI_UNAVAILABLE' }))).repeats,
  ).toEqual([])
  expect(readDelays([bar(0), bar(1), bar(1), bar(2)]).repeats).toEqual([])
  expect(readDelays([bar(0), { ...bar(1), aiLatencyMillis: 0 }, bar(2)]).repeats).toEqual([])
})
