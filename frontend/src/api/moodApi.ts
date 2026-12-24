import { getAuthJson, requestJson } from './http'
import type { MoodKey, TradingMoods } from './moodTypes'

const MOOD_API = '/api/v1/discipline/mood'

/** Query key of the trading moods; under "discipline" so a limit saved by hand refreshes it. */
export const MOOD_KEY = ['discipline', 'mood'] as const

/** The current trading mood and what each mood would change. Changes nothing. */
export function fetchTradingMoods(): Promise<TradingMoods> {
  return getAuthJson<TradingMoods>(MOOD_API)
}

/**
 * Picks a mood. Stricter limits apply now; looser ones wait for the next reset.
 *
 * @param mood the mood to pick
 */
export function pickTradingMood(mood: MoodKey): Promise<TradingMoods> {
  return requestJson<TradingMoods>(MOOD_API, { method: 'PUT', auth: true, body: { mood } })
}
