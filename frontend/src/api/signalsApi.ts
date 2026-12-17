import { getAuthJson, requestJson } from './http'
import type {
  LiveAnalysis,
  SignalPolicy,
  TargetCheck,
  TradingStyle,
  TradingStyles,
} from './signalsTypes'

const SIGNALS_API = '/api/v1/signals'

/** The trading styles and every instrument's choice (ADR-0029). */
export function fetchTradingStyles(): Promise<TradingStyles> {
  return getAuthJson<TradingStyles>(`${SIGNALS_API}/styles`)
}

/** The signal policy in effect (U11): AI read cadence and setup-quality sizing. Read only. */
export function fetchSignalPolicy(): Promise<SignalPolicy> {
  return getAuthJson<SignalPolicy>(`${SIGNALS_API}/policy`)
}

/**
 * Chooses one instrument's trading style; it applies from the next close of its candle size.
 *
 * @param symbol instrument symbol
 * @param style SCALP, INTRADAY or SWING
 */
export function chooseTradingStyle(symbol: string, style: TradingStyle): Promise<TradingStyles> {
  return requestJson<TradingStyles>(`${SIGNALS_API}/styles/${encodeURIComponent(symbol)}`, {
    method: 'PUT',
    auth: true,
    body: { style },
  })
}

/**
 * "Analyse now": the autopilot's rules and AI on the newest candle. Never trades.
 *
 * @param symbol instrument symbol
 */
export function analyseNow(symbol: string): Promise<LiveAnalysis> {
  return requestJson<LiveAnalysis>(`${SIGNALS_API}/analyse/${encodeURIComponent(symbol)}`, {
    method: 'POST',
    auth: true,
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
