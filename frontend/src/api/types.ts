/**
 * Shapes returned by the backend's /api/v1/market endpoints. They mirror the Java records
 * TickerView and FeedStatusView in backend/modules/api.
 */

/**
 * Latest price of one instrument. Prices are decimal strings (not numbers) so no precision is lost
 * in JSON; convert only for display or charting.
 */
export interface Ticker {
  symbol: string
  lastPrice: string
  markPrice: string | null
  bestBid: string | null
  bestAsk: string | null
  volume24h: string | null
  /** Exchange time, ISO-8601. */
  timestamp: string | null
  /** True when the backend considers the price too old to trust. */
  stale: boolean
}

/** Connection state of the backend's exchange feed. */
export type FeedState = 'CONNECTED' | 'CONNECTING' | 'RECONNECTING' | 'STOPPED'

/** Health of the backend's live price feed. */
export interface FeedStatus {
  state: FeedState
  since: string
  lastTickAt: string | null
  symbols: string[]
}
