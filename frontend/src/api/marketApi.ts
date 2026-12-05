import type { FeedStatus, Ticker } from './types'

/** All market endpoints live under this path; Vite proxies it to the backend in development. */
export const MARKET_API = '/api/v1/market'

/** URL of the server-sent event stream of live prices. */
export const PRICE_STREAM_URL = `${MARKET_API}/stream`

/**
 * Error thrown for any non-2xx response. Carries the HTTP status so callers can tell "not found"
 * from "server down".
 */
export class ApiError extends Error {
  readonly status: number

  /**
   * @param status HTTP status code
   * @param message human-readable description
   */
  constructor(status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

/**
 * GETs a JSON resource and fails on non-2xx responses.
 *
 * @param path absolute API path
 * @returns the parsed body
 */
async function getJson<T>(path: string): Promise<T> {
  const response = await fetch(path, { headers: { Accept: 'application/json' } })
  if (!response.ok) {
    throw new ApiError(response.status, `GET ${path} failed with ${response.status}`)
  }
  return (await response.json()) as T
}

/** Fetches the latest price of every followed instrument. */
export function fetchTickers(): Promise<Ticker[]> {
  return getJson<Ticker[]>(`${MARKET_API}/tickers`)
}

/** Fetches the health of the backend's exchange feed. */
export function fetchFeedStatus(): Promise<FeedStatus> {
  return getJson<FeedStatus>(`${MARKET_API}/status`)
}
