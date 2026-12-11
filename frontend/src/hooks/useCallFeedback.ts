import { useQuery } from '@tanstack/react-query'
import { fetchCallFeedback } from '../api/insightsApi'
import type { CallFeedback } from '../api/insightsTypes'

/** Query key of your call ratings, shared by every page that shows them. */
export const CALL_FEEDBACK_KEY = ['insights', 'call-feedback'] as const

/** How far back ratings are loaded; older calls simply show no rating. */
const FEEDBACK_DAYS = 30

/**
 * Your ratings of the AI's calls in the last 30 days, by decision id. One shared query, so the
 * Autopilot card, the AI Insights list and the decision panel show the same rating at once.
 */
export function useCallFeedback(): ReadonlyMap<number, CallFeedback> {
  const { data } = useQuery({
    queryKey: CALL_FEEDBACK_KEY,
    queryFn: () => fetchCallFeedback(FEEDBACK_DAYS),
    staleTime: 60_000,
    select: (list) => new Map(list.map((f) => [f.decisionId, f])),
  })
  return data ?? EMPTY
}

const EMPTY: ReadonlyMap<number, CallFeedback> = new Map()
