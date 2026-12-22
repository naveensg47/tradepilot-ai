import { useQuery } from '@tanstack/react-query'
import { fetchLevelCalls } from '../api/insightsApi'

/** New calls come with the AI's reads, minutes apart. */
export const LEVEL_CALLS_POLL_MS = 30_000

/**
 * The AI's level calls on one instrument (ADR-0122), shared by the chart and the card under it so
 * both show the same call and only one request is made.
 *
 * @param symbol instrument
 */
export function useLevelCalls(symbol: string) {
  return useQuery({
    queryKey: ['insights', 'level-calls', symbol],
    queryFn: () => fetchLevelCalls(symbol),
    refetchInterval: LEVEL_CALLS_POLL_MS,
  })
}
