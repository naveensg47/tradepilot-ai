import { useQuery } from '@tanstack/react-query'
import { fetchMarketClosures } from '../api/insightsApi'
import type { MarketClosure } from '../api/insightsTypes'

/** The markets closed right now, refreshed every minute, with whether that is still being loaded. */
export function useClosuresQuery() {
  return useQuery({
    queryKey: ['insights', 'closures'],
    queryFn: fetchMarketClosures,
    refetchInterval: 60_000,
  })
}

/** The markets closed right now; empty while loading or on an error. */
export function useMarketClosures(): readonly MarketClosure[] {
  return useClosuresQuery().data ?? []
}
