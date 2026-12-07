import type {
  DecisionSummary,
  MarketRegime,
  SignalStatus,
  TrackerEvent,
  TradeDirection,
} from '../api/insightsTypes'
import type { ChartTimeframe } from '../api/types'
import { bucketStart, type ChartLevel, type ChartMarker } from './candles'

/** Plain-words label of each regime. */
export const REGIME_LABELS: Readonly<Record<MarketRegime, string>> = {
  TRENDING_UP: 'Trending up',
  TRENDING_DOWN: 'Trending down',
  RANGING: 'Ranging',
  CHAOTIC: 'Chaotic (stay out)',
}

/** Plain-words label of each skip reason (SkipReason in the signal module). */
export const SKIP_LABELS: Readonly<Record<string, string>> = {
  INSUFFICIENT_HISTORY: 'Not enough history',
  REGIME_CHAOTIC: 'Stayed out: chaotic market',
  AI_UNAVAILABLE: 'AI unavailable',
  NO_SETUP: 'No setup',
  LOW_CONVICTION: 'Conviction too low',
  COUNTER_TREND: 'Against the trend',
  LOW_REWARD_TO_RISK: 'Reward-to-risk too low',
  SIZE_TOO_SMALL: 'Size below one contract',
}

/**
 * Short title of a decision, for example "Long · Taken" or "Stayed out: chaotic market".
 *
 * @param d the decision
 */
export function decisionTitle(d: DecisionSummary): string {
  if (d.outcome === 'SIGNAL') {
    return `${directionLabel(d.direction)} · Taken`
  }
  return d.skipReason ? (SKIP_LABELS[d.skipReason] ?? d.skipReason) : 'Skipped'
}

/** "Long" or "Short", or an empty string. */
export function directionLabel(direction: TradeDirection | null): string {
  return direction === 'LONG' ? 'Long' : direction === 'SHORT' ? 'Short' : ''
}

/**
 * Chart markers for decisions: an arrow for each signal and, when asked, a small dot for each
 * skipped candle. Each marker sits on the candle the decision was about, bucketed to the chart's
 * timeframe (a 1h decision on a 4h chart marks the 4h candle that contains it).
 *
 * @param decisions decisions of one symbol
 * @param timeframe chart timeframe
 * @param includeSkipped also mark skipped candles
 */
export function decisionMarkers(
  decisions: readonly DecisionSummary[],
  timeframe: ChartTimeframe,
  includeSkipped: boolean,
): ChartMarker[] {
  return decisions
    .filter((d) => d.outcome === 'SIGNAL' || includeSkipped)
    .map((d) => ({
      time: bucketStart(Date.parse(d.candleOpenTime) / 1000, timeframe),
      kind: d.outcome === 'SIGNAL' ? (d.direction === 'SHORT' ? 'short' : 'long') : 'skip',
      text: d.outcome === 'SIGNAL' ? `#${d.id} ${directionLabel(d.direction)}` : '',
    }))
}

/**
 * Entry, stop and target lines of a signal, labelled for the chart. Empty for a skipped decision.
 *
 * @param d the decision
 */
export function decisionLevels(d: DecisionSummary): ChartLevel[] {
  const lines: [string | null, string, ChartLevel['kind']][] = [
    [d.entry, 'Entry', 'entry'],
    [d.stop, 'Stop', 'stop'],
    [d.target1, 'T1', 'target'],
    [d.target2, 'T2', 'target'],
    [d.target3, 'T3', 'target'],
  ]
  return lines
    .filter(([price]) => price != null && Number.isFinite(Number(price)))
    .map(([price, title, kind]) => ({ price: Number(price), title: `${title} #${d.id}`, kind }))
}

/** Plain-words label of each tracker state. */
export const SIGNAL_STATUS_LABELS: Readonly<Record<SignalStatus, string>> = {
  NEW: 'Waiting for entry',
  ACTIVE: 'Active',
  EXPIRED: 'Expired (entry not reached)',
  STOPPED: 'Stopped',
  TARGET_HIT: 'Target 3 hit',
  TIMED_OUT: 'Timed out',
}

/** Plain-words label of each tracker step. */
export const TRACKER_EVENT_LABELS: Readonly<Record<TrackerEvent['type'], string>> = {
  ACTIVATED: 'Entry reached',
  TARGET1: 'Target 1 reached',
  TARGET2: 'Target 2 reached',
  TARGET3: 'Target 3 reached',
  STOPPED: 'Stop hit',
  EXPIRED: 'Expired',
  TIMED_OUT: 'Time stop',
}

/**
 * Short outcome of a signal's paper trade, for example "Stopped · -1R" or "Active".
 *
 * @param status tracker state, or null for a skip
 * @param resultR result in R once closed
 * @returns the text, or null for a skip
 */
export function signalOutcome(status: SignalStatus | null, resultR: string | null): string | null {
  if (!status) {
    return null
  }
  const label = SIGNAL_STATUS_LABELS[status]
  if (resultR == null || status === 'EXPIRED') {
    return label
  }
  const r = Number(resultR)
  return `${label} · ${r > 0 ? '+' : ''}${r}R`
}
