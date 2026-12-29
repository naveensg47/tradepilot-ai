import { ApiError, getAuthJson, requestJson } from './http'
import { withRange, type TimeRange } from './timeRange'
import type {
  CallFeedback,
  CallVerdict,
  DailyReview,
  DecisionDetail,
  DecisionOutcome,
  DecisionSummary,
  LevelCalls,
  MarketClosure,
  ReadyTrade,
  Scorecard,
} from './insightsTypes'

const INSIGHTS_API = '/api/v1/insights'

/** Filters of {@link fetchDecisions}. */
export interface DecisionFilter extends TimeRange {
  symbol?: string
  outcome?: DecisionOutcome
  /** Newest first; the backend allows at most 500. */
  limit?: number
}

/**
 * Fetches recent decisions, newest first. Needs a signed-in user.
 *
 * @param filter optional symbol, outcome, range and limit
 */
export function fetchDecisions(filter: DecisionFilter = {}): Promise<DecisionSummary[]> {
  const query = new URLSearchParams()
  if (filter.symbol) query.set('symbol', filter.symbol)
  if (filter.outcome) query.set('outcome', filter.outcome)
  query.set('limit', String(filter.limit ?? 100))
  return getAuthJson<DecisionSummary[]>(`${INSIGHTS_API}/decisions?${withRange(query, filter)}`)
}

/**
 * Fetches one decision with its inputs, reasoning and plan.
 *
 * @param id decision id
 */
export function fetchDecision(id: number): Promise<DecisionDetail> {
  return getAuthJson<DecisionDetail>(`${INSIGHTS_API}/decisions/${id}`)
}

/**
 * Fetches the prediction scorecard: every call of a period and how it turned out.
 *
 * @param period the last 1 to 90 days, or an exact range with a start
 */
export function fetchScorecard(period: number | TimeRange): Promise<Scorecard> {
  const query =
    typeof period === 'number'
      ? new URLSearchParams({ days: String(period) })
      : withRange(new URLSearchParams(), period)
  return getAuthJson<Scorecard>(`${INSIGHTS_API}/scorecard?${query}`)
}

/**
 * Fetches the trades the AI is waiting to enter, oldest first: on one instrument, or on all when
 * no symbol is given. A backend that
 * does not have the endpoint yet answers 404; that is read as "no waiting trades", so the chart
 * simply shows none.
 *
 * @param symbol exchange symbol, or undefined for every instrument
 */
export async function fetchReadyTrades(symbol?: string): Promise<ReadyTrade[]> {
  const query = symbol ? `?symbol=${encodeURIComponent(symbol)}` : ''
  try {
    return await getAuthJson<ReadyTrade[]>(`${INSIGHTS_API}/ready-trades${query}`)
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) {
      return []
    }
    throw error
  }
}

/**
 * Fetches the newest morning report (the nightly review of the previous day), or null when none
 * has been written yet. A backend without the endpoint also answers 404, read as null.
 *
 * @param date day to read, yyyy-MM-dd; the newest when omitted
 */
export async function fetchDailyReview(date?: string): Promise<DailyReview | null> {
  const query = date ? `?date=${encodeURIComponent(date)}` : ''
  try {
    return await getAuthJson<DailyReview>(`${INSIGHTS_API}/daily-review${query}`)
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) {
      return null
    }
    throw error
  }
}

/**
 * Writes the review now instead of waiting for the night run. Costs one AI call.
 *
 * @param date day to review, yyyy-MM-dd; yesterday when omitted
 */
export function runDailyReview(date?: string): Promise<DailyReview> {
  const query = date ? `?date=${encodeURIComponent(date)}` : ''
  return requestJson<DailyReview>(`${INSIGHTS_API}/daily-review/run${query}`, {
    method: 'POST',
    auth: true,
  })
}

/**
 * Fetches your ratings of the AI's calls in the last days, newest first. A backend without the
 * endpoint answers 404, read as "none yet".
 *
 * @param days how far back
 */
export async function fetchCallFeedback(days = 30): Promise<CallFeedback[]> {
  try {
    return await getAuthJson<CallFeedback[]>(`${INSIGHTS_API}/calls/feedback?days=${days}`)
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) {
      return []
    }
    throw error
  }
}

/**
 * Saves (or replaces) your rating of one call.
 *
 * @param decisionId the call
 * @param verdict thumbs up (GOOD) or down (BAD)
 * @param note optional, at most 500 characters
 */
export function saveCallFeedback(
  decisionId: number,
  verdict: CallVerdict,
  note?: string,
): Promise<CallFeedback> {
  return requestJson<CallFeedback>(`${INSIGHTS_API}/calls/${decisionId}/feedback`, {
    method: 'PUT',
    auth: true,
    body: { verdict, note: note?.trim() ? note.trim() : null },
  })
}

/**
 * Removes your rating of one call.
 *
 * @param decisionId the call
 */
export function deleteCallFeedback(decisionId: number): Promise<void> {
  return requestJson<void>(`${INSIGHTS_API}/calls/${decisionId}/feedback`, {
    method: 'DELETE',
    auth: true,
  })
}

/**
 * Fetches what the AI expects at the next support and resistance, with how its finished calls
 * turned out (ADR-0122).
 *
 * @param symbol instrument
 */
export function fetchLevelCalls(symbol: string): Promise<LevelCalls> {
  return getAuthJson<LevelCalls>(`${INSIGHTS_API}/level-calls?symbol=${encodeURIComponent(symbol)}`)
}

/**
 * Fetches the markets that are closed now, empty when all are open. A backend without the endpoint
 * answers 404, read as "none closed".
 */
export async function fetchMarketClosures(): Promise<MarketClosure[]> {
  try {
    return await getAuthJson<MarketClosure[]>(`${INSIGHTS_API}/closures`)
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) {
      return []
    }
    throw error
  }
}
