import { getAuthJson, requestJson } from './http'
import type { PastDay, PastDayAi, PastDayMarket } from './pastDayTypes'

const API = '/api/v1/past-days'

/** The markets of every account with the days that can be picked (ADR-0200). */
export function fetchPastDayMarkets(): Promise<PastDayMarket[]> {
  return getAuthJson<PastDayMarket[]>(API)
}

/** A past day with the trades of the strategies. It costs nothing. */
export function fetchPastDay(market: string, day: string): Promise<PastDay> {
  return getAuthJson<PastDay>(`${API}/${market}/${day}`)
}

/** The AI's part of a past day, with what it would cost. */
export function fetchPastDayAi(market: string, day: string): Promise<PastDayAi> {
  return getAuthJson<PastDayAi>(`${API}/${market}/${day}/ai`)
}

/** Lets the AI trade a past day. It costs money, inside the daily AI limit. */
export function startPastDayAi(
  market: string,
  day: string,
  everyMinutes: number,
): Promise<PastDayAi> {
  return requestJson<PastDayAi>(`${API}/${market}/${day}/ai`, {
    method: 'POST',
    auth: true,
    body: { everyMinutes },
  })
}

/** Stops the AI on a past day; answers already given are billed and kept. */
export function stopPastDayAi(market: string, day: string): Promise<PastDayAi> {
  return requestJson<PastDayAi>(`${API}/${market}/${day}/ai/stop`, { method: 'POST', auth: true })
}
