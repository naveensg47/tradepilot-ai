import { getAuthJson, requestJson } from './http'
import type {
  HardDays,
  PastDay,
  PastDayAi,
  PastDayChains,
  PastDayGame,
  PastDayMarket,
  PastDayOrder,
  PastDayResult,
  Practice,
  PracticeRound,
} from './pastDayTypes'

const API = '/api/v1/past-days'

/** The markets of every account with the days that can be picked (ADR-0200). */
export function fetchPastDayMarkets(): Promise<PastDayMarket[]> {
  return getAuthJson<PastDayMarket[]>(API)
}

/** A past day with the trades of the strategies. It costs nothing. */
export function fetchPastDay(market: string, day: string): Promise<PastDay> {
  return getAuthJson<PastDay>(`${API}/${market}/${day}`)
}

/** The calls and puts of a past day, for a market traded with options (ADR-0213). */
export function fetchPastDayOptions(market: string, day: string): Promise<PastDayChains> {
  return getAuthJson<PastDayChains>(`${API}/${market}/${day}/options`)
}

/** The days a market moved most, for the worst-day test (ADR-0204). */
export function fetchHardDays(market: string): Promise<HardDays> {
  return getAuthJson<HardDays>(`${API}/${market}/hardest`)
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

/** A random day the user has not played yet (ADR-0203). */
export function fetchHiddenDay(market: string): Promise<{ day: string }> {
  return getAuthJson<{ day: string }>(`${API}/${market}/hidden`)
}

/** What becomes of the user's orders on a day. Nothing is stored. */
export function playOrders(
  market: string,
  day: string,
  orders: readonly PastDayOrder[],
): Promise<PastDayResult> {
  return requestJson<PastDayResult>(`${API}/${market}/${day}/own`, {
    method: 'POST',
    auth: true,
    body: { orders },
  })
}

/** Ends a game; only the first result of a day counts. */
export function finishGame(
  market: string,
  day: string,
  orders: readonly PastDayOrder[],
): Promise<PastDayGame[]> {
  return requestJson<PastDayGame[]>(`${API}/${market}/${day}/own/finish`, {
    method: 'POST',
    auth: true,
    body: { orders },
  })
}

/** Every finished game, newest first. */
export function fetchGames(): Promise<PastDayGame[]> {
  return getAuthJson<PastDayGame[]>(`${API}/games`)
}

/** The user's practice on an account: streak and newest rounds (ADR-0205). */
export function fetchPractice(account: PastDayMarket['account']): Promise<Practice> {
  return getAuthJson<Practice>(`${API}/practice?account=${account}`)
}

/** Starts today's practice round, or returns the one already started. */
export function startPractice(account: PastDayMarket['account']): Promise<PracticeRound> {
  return requestJson<PracticeRound>(`${API}/practice?account=${account}`, {
    method: 'POST',
    auth: true,
  })
}
