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

/** Contract specification of a followed instrument (InstrumentView). */
export interface InstrumentInfo {
  symbol: string
  contractType: string
  /** Minimum price step, for example "0.5"; prices are shown rounded to it. */
  tickSize: string
  contractValue: string
  tradable: boolean
}

/** Candle sizes the chart offers; the backend stores 1h and fetches the others from Delta. */
export type ChartTimeframe = '5m' | '15m' | '1h' | '4h' | '1d'

/** One closed candle (CandleView): open time in Unix seconds, prices as decimal strings. */
export interface CandleBar {
  time: number
  open: string
  high: string
  low: string
  close: string
  volume: string
}

/** Funding rate and open interest (MarketContextView); available is false during an outage. */
export interface MarketContext {
  symbol: string
  available: boolean
  fundingRatePct: string | null
  openInterestContracts: string | null
  openInterestUsd: string | null
  openInterestChangeUsd6h: string | null
  timestamp: string | null
}

/** One headline from a public news feed (NewsView.HeadlineView, Phase 3b). */
export interface NewsHeadline {
  title: string
  source: string
  url: string | null
  publishedAt: string
}

/** The crypto Fear and Greed Index, with the credit its provider asks to show next to it. */
export interface FearGreed {
  /** 0 = extreme fear, 100 = extreme greed. */
  value: number
  label: string
  asOf: string
  attribution: string
  attributionUrl: string
}

/** A high-impact scheduled event coming up. */
export interface UpcomingEvent {
  title: string
  eventTime: string
}

/** News around one instrument (NewsView): what the AI is given at each candle close. */
export interface MarketNews {
  symbol: string
  headlines: NewsHeadline[]
  fearGreed: FearGreed | null
  upcomingEvents: UpcomingEvent[]
}

/** Who is pushing a market now (GET /api/v1/market/order-flow, ADR-0079). */
export interface OrderFlow {
  symbol: string
  /** Buyers' share of the last few minutes' volume, 0 to 100. */
  buyPercent: number
  /** Sellers' share, 0 to 100; adds up to 100 with buyers. */
  sellPercent: number
  /** Contracts bought by takers, as a decimal string. */
  buyVolume: string
  /** Contracts sold by takers, as a decimal string. */
  sellVolume: string
  trades: number
  windowSeconds: number
  control: 'BUYERS' | 'SELLERS' | 'BALANCED' | 'TOO_QUIET'
  /** The share at which a side counts as in control. */
  controlPercent: number
  at: string
}
