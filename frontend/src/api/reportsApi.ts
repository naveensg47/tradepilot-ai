import { getAuthJson, requestJson } from './http'
import type {
  BaselineComparison,
  CloseTrace,
  ExecutionQualityReport,
  GoLiveReadiness,
  MapReplayReport,
  OpportunityFunnel,
  PerformanceReport,
  ReportPeriod,
  WhatIfReport,
} from './reportsTypes'
import { venueParam, type Venue } from './venueApi'
import type { DayReplay, PlanComparison } from './dayReplayTypes'

const REPORTS_API = '/api/v1/reports'

/**
 * The performance report for a period (ADR-0055).
 *
 * @param period week, month, quarter or all
 * @param venue which Delta account; the one in use when left out
 */
export function fetchPerformance(period: ReportPeriod, venue?: Venue): Promise<PerformanceReport> {
  return getAuthJson<PerformanceReport>(
    `${REPORTS_API}/performance?period=${period}${venueParam(venue)}`,
  )
}

/** Whether the testnet record is good enough for real money, check by check. */
export function fetchGoLive(): Promise<GoLiveReadiness> {
  return getAuthJson<GoLiveReadiness>(`${REPORTS_API}/go-live`)
}

/**
 * The AI's finished calls replayed under other rules (ADR-0058).
 *
 * @param days how many days back, 7, 14 or 30 in the app
 */
export function fetchWhatIf(days: number): Promise<WhatIfReport> {
  return getAuthJson<WhatIfReport>(`${REPORTS_API}/what-if?days=${days}`)
}

/**
 * How the autopilot's orders turned plans into fills (ADR-0063).
 *
 * @param period week, month, quarter or all
 * @param venue which Delta account; the one in use when left out
 */
export function fetchExecution(
  period: ReportPeriod,
  venue?: Venue,
): Promise<ExecutionQualityReport> {
  return getAuthJson<ExecutionQualityReport>(
    `${REPORTS_API}/execution?period=${period}${venueParam(venue)}`,
  )
}

/**
 * Where ideas are lost between the AI's read and a winning trade (ADR-0063).
 *
 * @param period week, month, quarter or all
 * @param venue which Delta account; the one in use when left out
 */
export function fetchFunnel(period: ReportPeriod, venue?: Venue): Promise<OpportunityFunnel> {
  return getAuthJson<OpportunityFunnel>(
    `${REPORTS_API}/funnel?period=${period}${venueParam(venue)}`,
  )
}

/**
 * Replays the AI's stored trade maps on real-market 1-minute candles (ADR-0063). Takes seconds;
 * the server answers 409 while another replay runs.
 *
 * @param days how many days back, 1 to 30
 */
export function runMapReplay(days: number): Promise<MapReplayReport> {
  return requestJson<MapReplayReport>(`${REPORTS_API}/map-replay?days=${days}`, {
    method: 'POST',
    auth: true,
  })
}

/**
 * One past day of one instrument for playback on the chart (ADR-0066). The first request for a day
 * may fetch its 1-minute history, so it can take a few seconds.
 *
 * @param symbol instrument, for example XAUTUSD
 * @param date the day in IST, yyyy-MM-dd
 * @param asOf optional ISO moment (R17): only what was known then, with no "if left to run"
 */
export function fetchDayReplay(symbol: string, date: string, asOf?: string): Promise<DayReplay> {
  const query = new URLSearchParams({ symbol, date })
  if (asOf) query.set('asOf', asOf)
  return getAuthJson<DayReplay>(`${REPORTS_API}/day-replay?${query}`)
}

/**
 * Each plan of a past day next to the trade it led to (R17): "if left to run" against what
 * actually happened.
 *
 * @param symbol instrument
 * @param date the day in IST, yyyy-MM-dd
 */
export function fetchDayReplayCompare(symbol: string, date: string): Promise<PlanComparison[]> {
  const query = new URLSearchParams({ symbol, date })
  return getAuthJson<PlanComparison[]>(`${REPORTS_API}/day-replay/compare?${query}`)
}

/**
 * What became of each recent candle close (R11, ADR-0082): the read and every idea it armed.
 *
 * @param hours how many hours back, 1 to 72
 * @param symbol instrument, or null for all
 */
export function fetchCloseTrace(hours: number, symbol: string | null): Promise<CloseTrace[]> {
  const params = new URLSearchParams({ hours: String(hours) })
  if (symbol) params.set('symbol', symbol)
  return getAuthJson<CloseTrace[]>(`${REPORTS_API}/close-trace?${params.toString()}`)
}

/**
 * The AI against the code's own chart reading on the same closes (R16, ADR-0087).
 *
 * @param days 1 to 30
 */
export function fetchAiBaseline(days: number): Promise<BaselineComparison> {
  return getAuthJson<BaselineComparison>(`${REPORTS_API}/ai-baseline?days=${days}`)
}
