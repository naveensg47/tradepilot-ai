import { getAuthJson, requestJson } from './http'
import type {
  ExecutionQualityReport,
  GoLiveReadiness,
  MapReplayReport,
  OpportunityFunnel,
  PerformanceReport,
  ReportPeriod,
  WhatIfReport,
} from './reportsTypes'

const REPORTS_API = '/api/v1/reports'

/**
 * The performance report for a period (ADR-0055).
 *
 * @param period week, month, quarter or all
 */
export function fetchPerformance(period: ReportPeriod): Promise<PerformanceReport> {
  return getAuthJson<PerformanceReport>(`${REPORTS_API}/performance?period=${period}`)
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
 */
export function fetchExecution(period: ReportPeriod): Promise<ExecutionQualityReport> {
  return getAuthJson<ExecutionQualityReport>(`${REPORTS_API}/execution?period=${period}`)
}

/**
 * Where ideas are lost between the AI's read and a winning trade (ADR-0063).
 *
 * @param period week, month, quarter or all
 */
export function fetchFunnel(period: ReportPeriod): Promise<OpportunityFunnel> {
  return getAuthJson<OpportunityFunnel>(`${REPORTS_API}/funnel?period=${period}`)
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
