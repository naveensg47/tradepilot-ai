import { useQuery } from '@tanstack/react-query'
import { fetchMarketClosures } from '../api/insightsApi'
import type { MarketClosure } from '../api/insightsTypes'

/** The markets closed right now, refreshed every minute; empty while loading or on an error. */
export function useMarketClosures(): readonly MarketClosure[] {
  const { data } = useQuery({
    queryKey: ['insights', 'closures'],
    queryFn: fetchMarketClosures,
    refetchInterval: 60_000,
  })
  return data ?? []
}
