import { getAuthJson, requestJson } from './http'
import type { SignalTimeframe, SignalTimeframes, TargetCheck } from './signalsTypes'

const SIGNALS_API = '/api/v1/signals'

/** Every instrument's signal candle size and what a day costs in AI. */
export function fetchSignalTimeframes(): Promise<SignalTimeframes> {
  return getAuthJson<SignalTimeframes>(`${SIGNALS_API}/timeframes`)
}

/**
 * Chooses one instrument's signal candle size; it applies from the next close of that size.
 *
 * @param symbol instrument symbol
 * @param timeframe 15m, 1h or 4h
 */
export function chooseSignalTimeframe(
  symbol: string,
  timeframe: SignalTimeframe,
): Promise<SignalTimeframes> {
  return requestJson<SignalTimeframes>(`${SIGNALS_API}/timeframes/${encodeURIComponent(symbol)}`, {
    method: 'PUT',
    auth: true,
    body: { timeframe },
  })
}

/**
 * Runs the target check: how often past setups reached the point target before the stop.
 *
 * @param symbol instrument symbol
 * @param points target in price points; the server's default for the instrument when omitted
 */
export function fetchTargetCheck(symbol: string, points?: number): Promise<TargetCheck> {
  const query = new URLSearchParams({ symbol })
  if (points != null) {
    query.set('points', String(points))
  }
  return getAuthJson<TargetCheck>(`${SIGNALS_API}/target-check?${query.toString()}`)
}
