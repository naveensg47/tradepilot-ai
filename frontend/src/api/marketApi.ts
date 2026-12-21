import { getJson } from './http'
import type {
  CandleBar,
  CandleSource,
  ChartTimeframe,
  FeedStatus,
  InstrumentInfo,
  MarketContext,
  MarketNews,
  MarketRadar,
  OrderFlow,
  Ticker,
} from './types'

/** All market endpoints live under this path; Vite proxies it to the backend in development. */
export const MARKET_API = '/api/v1/market'

/** URL of the server-sent event stream of live prices. */
export const PRICE_STREAM_URL = `${MARKET_API}/stream`

/** Fetches the latest price of every followed instrument. */
export function fetchTickers(): Promise<Ticker[]> {
  return getJson<Ticker[]>(`${MARKET_API}/tickers`)
}

/** Fetches the health of the backend's exchange feed. */
export function fetchFeedStatus(): Promise<FeedStatus> {
  return getJson<FeedStatus>(`${MARKET_API}/status`)
}

/** Fetches who is pushing each instrument now: buyers' and sellers' share (ADR-0079). */
export function fetchOrderFlow(): Promise<OrderFlow[]> {
  return getJson<OrderFlow[]>(`${MARKET_API}/order-flow`)
}

/** Fetches the multi-timeframe market radar: 1m, 3m and 5m setups per instrument (R15). */
export function fetchMarketRadar(): Promise<MarketRadar[]> {
  return getJson<MarketRadar[]>(`${MARKET_API}/radar`)
}

/** Fetches the followed instruments with their tick size. */
export function fetchInstruments(): Promise<InstrumentInfo[]> {
  return getJson<InstrumentInfo[]>(`${MARKET_API}/instruments`)
}

/**
 * Fetches closed candles for a chart, oldest first.
 *
 * @param symbol exchange symbol
 * @param timeframe candle size
 * @param limit number of candles (the backend allows at most 1000)
 */
export function fetchCandles(
  symbol: string,
  timeframe: ChartTimeframe,
  limit = 300,
): Promise<CandleBar[]> {
  const query = new URLSearchParams({ timeframe, limit: String(limit) })
  return getJson<CandleBar[]>(`${MARKET_API}/candles/${encodeURIComponent(symbol)}?${query}`)
}

/**
 * Fetches funding rate and open interest of one instrument.
 *
 * @param symbol exchange symbol
 */
export function fetchMarketContext(symbol: string): Promise<MarketContext> {
  return getJson<MarketContext>(`${MARKET_API}/context/${encodeURIComponent(symbol)}`)
}

/**
 * Fetches recent headlines, the Fear and Greed Index and upcoming big news for one instrument.
 *
 * @param symbol exchange symbol
 */
export function fetchMarketNews(symbol: string): Promise<MarketNews> {
  return getJson<MarketNews>(`${MARKET_API}/news/${encodeURIComponent(symbol)}`)
}

/**
 * Where chart candles come from (ADR-0112). Older servers answer 404; callers then say nothing
 * about the candle source rather than guess.
 */
export function fetchCandleSource(): Promise<CandleSource> {
  return getJson<CandleSource>(`${MARKET_API}/candle-source`)
}
