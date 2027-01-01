import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchAccountStrategies, fetchLeague } from '../api/workshopApi'

/** Data of the strategy tools (ADR-0201). One hook per answer, shared by every account's pages. */

const SEARCHING_MS = 1_500
const QUIET_MS = 60_000

/** Strategies of an account; asked for often while a search runs. */
export function useAccountStrategies(account: string) {
  return useQuery({
    queryKey: ['workshop', account, 'strategies'],
    queryFn: () => fetchAccountStrategies(account),
    refetchInterval: (q) => (q.state.data?.search?.status === 'RUNNING' ? SEARCHING_MS : QUIET_MS),
  })
}

/** The league of an account. */
export function useLeague(account: string) {
  return useQuery({
    queryKey: ['workshop', account, 'league'],
    queryFn: () => fetchLeague(account),
    refetchInterval: QUIET_MS,
  })
}

/** A change to an account's strategies; afterwards everything that shows them is read again. */
export function useWorkshopChange<T>(account: string, change: (input: T) => Promise<unknown>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: change,
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ['workshop', account] }),
        // The paper trades pages name the strategies in use.
        queryClient.invalidateQueries({ queryKey: ['indexes', 'summary'] }),
      ]),
  })
}
