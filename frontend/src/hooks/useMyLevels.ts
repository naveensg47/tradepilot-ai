import { useQuery } from '@tanstack/react-query'
import { ApiError } from '../api/http'
import { fetchLevels } from '../api/levelsApi'

/**
 * Your levels on one instrument (ADR-0111), loaded once and shared by the chart and the panel.
 *
 * @param symbol instrument
 */
export function useMyLevels(symbol: string) {
  return useQuery({
    queryKey: ['levels', symbol],
    queryFn: () => fetchLevels(symbol),
    // Only the account that trades may draw levels; others get 403 and see a short note.
    retry: (count, error) => !(error instanceof ApiError && error.status === 403) && count < 2,
    refetchInterval: 60_000,
  })
}
