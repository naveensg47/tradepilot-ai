import { ApiError, getAuthJson } from './http'
import type {
  DecisionDetail,
  DecisionOutcome,
  DecisionSummary,
  ReadyTrade,
  Scorecard,
} from './insightsTypes'

const INSIGHTS_API = '/api/v1/insights'

/** Filters of {@link fetchDecisions}. */
export interface DecisionFilter {
  symbol?: string
  outcome?: DecisionOutcome
  /** Newest first; the backend allows at most 500. */
  limit?: number
}

/**
 * Fetches recent decisions, newest first. Needs a signed-in user.
 *
 * @param filter optional symbol, outcome and limit
 */
export function fetchDecisions(filter: DecisionFilter = {}): Promise<DecisionSummary[]> {
  const query = new URLSearchParams()
  if (filter.symbol) query.set('symbol', filter.symbol)
  if (filter.outcome) query.set('outcome', filter.outcome)
  query.set('limit', String(filter.limit ?? 100))
  return getAuthJson<DecisionSummary[]>(`${INSIGHTS_API}/decisions?${query}`)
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
 * Fetches the prediction scorecard: every call of the last days and how it turned out.
 *
 * @param days 1 to 90
 */
export function fetchScorecard(days: number): Promise<Scorecard> {
  return getAuthJson<Scorecard>(`${INSIGHTS_API}/scorecard?days=${days}`)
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
