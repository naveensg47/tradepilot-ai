import { getAuthJson, requestJson } from './http'

const LEVELS_API = '/api/v1/levels'

/** One level the trader drew on a chart (ADR-0111). Prices are strings so no decimals are lost. */
export interface UserLevel {
  id: number
  symbol: string
  price: string
  /** The trader's label, or null. */
  note: string | null
  createdAt: string
  /** When price last reached it (a Telegram ping was due), or null. */
  lastReachedAt: string | null
}

/**
 * Your levels on one instrument.
 *
 * @param symbol instrument, for example XAUTUSD
 */
export function fetchLevels(symbol: string): Promise<UserLevel[]> {
  return getAuthJson<UserLevel[]>(`${LEVELS_API}?symbol=${encodeURIComponent(symbol)}`)
}

/**
 * Draws a level.
 *
 * @param symbol instrument
 * @param price the level
 * @param note optional label, at most 60 characters
 */
export function addLevel(symbol: string, price: string, note?: string | null): Promise<UserLevel> {
  return requestJson<UserLevel>(LEVELS_API, {
    method: 'POST',
    auth: true,
    body: { symbol, price, note: note || null },
  })
}

/**
 * Moves or relabels a level.
 *
 * @param id the level
 * @param price the new price
 * @param note the label, or null for none
 */
export function moveLevel(id: number, price: string, note: string | null): Promise<UserLevel> {
  return requestJson<UserLevel>(`${LEVELS_API}/${id}`, {
    method: 'PUT',
    auth: true,
    body: { price, note: note || null },
  })
}

/**
 * Removes a level.
 *
 * @param id the level
 */
export function removeLevel(id: number): Promise<void> {
  return requestJson<void>(`${LEVELS_API}/${id}`, { method: 'DELETE', auth: true })
}
