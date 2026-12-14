/** How the safety rules behaved in the period (ADR-0055). */
export interface DisciplineRecord {
  /** Autopilot ideas the pre-trade check refused. */
  blockedByRules: number
  /** Trades placed although their check said no; must be 0. */
  tradesPastARule: number
  /** Kill switch, daily loss limit and break-after-losses stops. */
  safetyStops: number
  /** Times Delta showed something the app did not expect. */
  mismatches: number
}

/** One instrument's share of the result. */
export interface SymbolLine {
  symbol: string
  trades: number
  winRatePct: number
  netPnl: number
  expectancy: number
}

/** The running result after one trade. */
export interface EquityPoint {
  at: string
  tradeId: number
  cumulativePnl: number
}

/** Mirrors the backend's PerformanceReport. Money is USD after fees. */
export interface PerformanceReport {
  since: string | null
  trades: number
  wins: number
  losses: number
  winRatePct: number | null
  netPnl: number
  fees: number
  averageWin: number | null
  averageLoss: number | null
  expectancy: number
  expectancyR: number | null
  profitFactor: number | null
  bestTrade: number | null
  worstTrade: number | null
  maxDrawdown: number
  maxDrawdownPct: number | null
  longestWinStreak: number
  longestLossStreak: number
  currentStreak: number
  bySymbol: SymbolLine[]
  equityCurve: EquityPoint[]
  discipline: DisciplineRecord
}

/** Result of one go-live check. */
export type CheckResult = 'PASS' | 'NOT_YET' | 'NOT_MEASURED'

/** One go-live check. */
export interface GoLiveCheck {
  key: string
  title: string
  result: CheckResult
  detail: string
}

/** Mirrors the backend's GoLiveReadiness. */
export interface GoLiveReadiness {
  ready: boolean
  tradingSince: string | null
  checks: GoLiveCheck[]
}

/** Report periods. */
export type ReportPeriod = 'week' | 'month' | 'quarter' | 'all'

/** One rule replayed over the AI's finished calls, in R (ADR-0058). */
export interface WhatIfScenario {
  key: string
  label: string
  /** overall, conviction, instrument, side, session or exit. */
  group: string
  calls: number
  wins: number
  losses: number
  winRatePct: number | null
  totalR: number
  averageR: number | null
  maxDrawdownR: number
  /** True for the exit rules, estimated from the highest target reached. */
  estimate: boolean
}

/** The "what if" report: scenarios and plain-language findings (proposals only). */
export interface WhatIfReport {
  since: string
  days: number
  finishedCalls: number
  openCalls: number
  missedCalls: number
  minCalls: number
  scenarios: WhatIfScenario[]
  findings: string[]
}
