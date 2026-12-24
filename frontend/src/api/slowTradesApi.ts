import { getAuthJson, requestJson } from './http'
import type { SlowTrades } from './slowTradesTypes'

const SLOW_API = '/api/v1/autopilot/slow-trades'

/** The slow practice trades with their switch and record. */
export function fetchSlowTrades(): Promise<SlowTrades> {
  return getAuthJson<SlowTrades>(SLOW_API)
}

/**
 * Switches new practice trades on or off; an open one is still followed to its end.
 *
 * @param enabled true to let new ones start
 */
export function setSlowTrades(enabled: boolean): Promise<SlowTrades> {
  return requestJson<SlowTrades>(SLOW_API, { method: 'PUT', auth: true, body: { enabled } })
}
