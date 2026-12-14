import { getAuthJson } from './http'
import type { GoLiveReadiness, PerformanceReport, ReportPeriod } from './reportsTypes'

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
