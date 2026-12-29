import { getAuthJson } from './http'
import type { TradeReviews } from './tradeReviewTypes'

/** The reviews of trades closed in the last 30 days, and what keeps repeating (ADR-0135). */
export function fetchTradeReviews(): Promise<TradeReviews> {
  return getAuthJson<TradeReviews>('/api/v1/autopilot/trade-reviews')
}
