import { useQuery } from '@tanstack/react-query'
import { fetchTradeReviews } from '../api/tradeReviewApi'

/** The reviews of closed trades, shared by the card and the trades table (ADR-0135). */
export function useTradeReviews() {
  return useQuery({
    queryKey: ['autopilot', 'trade-reviews'],
    queryFn: fetchTradeReviews,
    refetchInterval: 60_000,
  })
}
