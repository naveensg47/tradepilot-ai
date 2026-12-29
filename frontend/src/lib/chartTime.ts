import type { UTCTimestamp } from 'lightweight-charts'

/**
 * India time on the charts (ADR-0172). The chart library knows no time zones: it writes every time as
 * UTC and starts a new day at midnight UTC. So the charts are given times moved ahead by India's
 * offset, and times that come back from a chart are moved back. India has no summer time, so the
 * offset never changes.
 */
const INDIA_OFFSET_SECONDS = 5.5 * 3600

/** The time to give to a chart for a real time in Unix seconds. */
export function toChartTime(seconds: number): UTCTimestamp {
  return (seconds + INDIA_OFFSET_SECONDS) as UTCTimestamp
}

/** The real time in Unix seconds behind a time that a chart reports. */
export function fromChartTime(time: number): number {
  return time - INDIA_OFFSET_SECONDS
}
