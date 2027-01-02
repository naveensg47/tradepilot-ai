import { getAuthJson } from './http'

/** A trade that starts if the running candle closes at or beyond a price (ADR-0210). */
export interface FormingTrade {
  symbol: string
  /** The strategy's name, as its trades carry it. */
  name: string
  /** What kind of strategy it is; null when the name already says it. */
  rule: string | null
  style: 'SCALP' | 'INTRADAY' | 'SWING'
  timeframe: string
  /** When the candle that decides closes. */
  closesAt: string
  direction: 'LONG' | 'SHORT'
  priceNow: number
  start: number
  stop: number
  target: number
  /** True when it would only practise, without an order. */
  practice: boolean
}

/** GET /api/v1/autopilot/forming. */
export interface Forming {
  at: string
  /** Strategies watching a market now, near a trade or not. */
  watched: number
  /** Nearest first. */
  trades: FormingTrade[]
}

/** The trades within reach now, with the price that starts each, its stop and its target. */
export function fetchForming(): Promise<Forming> {
  return getAuthJson<Forming>('/api/v1/autopilot/forming')
}
