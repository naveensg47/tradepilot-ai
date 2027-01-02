import { getAuthJson, requestJson } from './http'
import type { HourTrades } from './hourTradeTypes'

const HOUR_TRADES_API = '/api/v1/autopilot/hour-trades'

/** Query key of the trades at fixed hours. */
export const HOUR_TRADES_KEY = ['autopilot', 'hour-trades'] as const

/** The switch, the results and the practice of the trades at fixed hours. */
export function fetchHourTrades(): Promise<HourTrades> {
  return getAuthJson<HourTrades>(HOUR_TRADES_API)
}

/**
 * Starts or parks the gold rule's testnet orders; practice goes on either way.
 *
 * @param enabled true to let new orders start
 */
export function setHourTrades(enabled: boolean): Promise<HourTrades> {
  return requestJson<HourTrades>(HOUR_TRADES_API, { method: 'PUT', auth: true, body: { enabled } })
}
