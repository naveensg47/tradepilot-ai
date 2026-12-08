import { useQuery } from '@tanstack/react-query'
import { fetchAutopilotStatus } from '../api/autopilotApi'

/** Query key of the autopilot status; invalidate it after the kill switch or a settings change. */
export const AUTOPILOT_STATUS_KEY = ['autopilot', 'status'] as const

/**
 * The account's discipline status, refreshed every 10 seconds. The top bar and the Autopilot page
 * share one cached query.
 */
export function useAutopilotStatus() {
  return useQuery({
    queryKey: AUTOPILOT_STATUS_KEY,
    queryFn: fetchAutopilotStatus,
    refetchInterval: 10_000,
  })
}
