import { getAuthJson } from './http'
import type { IndexTradeFilm, TradeFilm } from './tradeFilmTypes'

/** The film of a finished Delta trade. */
export function fetchTradeFilm(id: number): Promise<TradeFilm> {
  return getAuthJson<TradeFilm>(`/api/v1/autopilot/trades/${id}/film`)
}

/** An ended Nifty or Sensex paper trade with the candles around it. */
export function fetchIndexTradeFilm(id: string): Promise<IndexTradeFilm> {
  return getAuthJson<IndexTradeFilm>(`/api/v1/indexes/trades/${encodeURIComponent(id)}/film`)
}
