import type { TradingStyle } from './signalsTypes'
import { getAuthJson, requestJson } from './http'
import type {
  BacktestDetail,
  BacktestRequest,
  BacktestSummary,
  StrategyConfig,
} from './backtestTypes'

const BACKTESTS_API = '/api/v1/backtests'

/**
 * Runs a backtest on stored candles and returns it with every trade (ADR-0027). No AI call; the
 * live settings are never changed.
 *
 * @param request what to test
 */
export function runBacktest(request: BacktestRequest): Promise<BacktestDetail> {
  return requestJson<BacktestDetail>(BACKTESTS_API, { method: 'POST', auth: true, body: request })
}

/** Past runs, newest first, without their trades. */
export function fetchBacktests(limit = 20): Promise<BacktestSummary[]> {
  return getAuthJson<BacktestSummary[]>(`${BACKTESTS_API}?limit=${limit}`)
}

/**
 * One past run with every trade and the rules it used.
 *
 * @param id run id
 */
export function fetchBacktest(id: number): Promise<BacktestDetail> {
  return getAuthJson<BacktestDetail>(`${BACKTESTS_API}/${id}`)
}

/**
 * The rules a backtest of one instrument and style uses now: the starting values of the "what if"
 * fields.
 *
 * @param symbol instrument symbol
 * @param style trading style (ADR-0029); the instrument's current one when omitted
 */
export function fetchLiveStrategy(symbol: string, style?: TradingStyle): Promise<StrategyConfig> {
  const query = new URLSearchParams({ symbol })
  if (style) {
    query.set('style', style)
  }
  return getAuthJson<StrategyConfig>(`${BACKTESTS_API}/live-strategy?${query.toString()}`)
}
