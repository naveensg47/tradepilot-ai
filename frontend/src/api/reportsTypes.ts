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

/**
 * One group's share of the result (ADR-0055 amendment 1): buys or sells, or one kind of market.
 * Money is USD after fees, so BTC and gold trades can share a row.
 */
export interface GroupLine {
  /** `LONG`/`SHORT`, or a market kind (`TRENDING_UP`, `TRENDING_DOWN`, `RANGING`, `CHAOTIC`, `UNKNOWN`). */
  key: string
  trades: number
  wins: number
  /** Null when the group had no trades. */
  winRatePct: number | null
  netPnl: number
  /** Average per trade; null when the group had no trades. */
  expectancy: number | null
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
  /** The account's trading mode now (R10); this report covers exchange trades only. */
  mode?: 'PAPER' | 'EXCHANGE'
  /** Closed trades whose fees were not recorded; left out of `fees`, not counted as zero. */
  feesUnknown?: number
  /** Buys and sells, always both rows (U08). Missing from an older server. */
  bySide?: GroupLine[]
  /** By the kind of market when each trade was decided (U08). Missing from an older server. */
  byMarketKind?: GroupLine[]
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

/** A reason and how often it happened. */
export interface ReasonCount {
  reason: string
  count: number
}

/** Execution numbers for one instrument or one source (ADR-0063). */
export interface ExecutionLine {
  /** Instrument, or READY_TRADE / READ for the source. */
  key: string
  sent: number
  filled: number
  unfilled: number
  rejected: number
  fillRatePct: number | null
  averageSlippagePoints: number | null
  medianSlippagePoints: number | null
  worstSlippagePoints: number | null
  averageSlippageR: number | null
}

/** One recent order, planned vs. filled. */
export interface ExecutionOrder {
  tradeId: number
  symbol: string
  source: string
  status: string
  sentAt: string
  plannedEntry: number
  entryPrice: number | null
  /** Positive = filled worse than planned. */
  slippagePoints: number | null
  slippageR: number | null
  signalToSendSeconds: number | null
  sendToFillSeconds: number | null
  note: string | null
}

/** Mirrors the backend's ExecutionQualityReport (ADR-0063). */
export interface ExecutionQualityReport {
  since: string | null
  sent: number
  rejected: number
  filled: number
  unfilled: number
  pending: number
  fillRatePct: number | null
  /** Positive = worse than planned, in R of the planned risk. */
  averageSlippageR: number | null
  betterOrEqualPct: number | null
  signalToSendMedianSeconds: number | null
  signalToSendP90Seconds: number | null
  sendToFillMedianSeconds: number | null
  sendToFillP90Seconds: number | null
  totalFees: number
  averageFeesR: number | null
  topRejectReasons: ReasonCount[]
  bySymbol: ExecutionLine[]
  bySource: ExecutionLine[]
  recent: ExecutionOrder[]
  /** The account's trading mode now (R10); this report covers exchange orders only. */
  mode?: 'PAPER' | 'EXCHANGE'
  /** False in paper mode with no orders: "not applicable", not zero. */
  ordersApplicable?: boolean
  /** Closed trades whose fees were not known; left out of the totals. */
  feesUnknown?: number
  /** Entries filled in this period from orders sent before it (counted in their own period). */
  filledFromEarlier?: number
}

/** One step of the funnel, with counts per instrument. */
export interface FunnelStep {
  key: string
  label: string
  total: number
  bySymbol: Record<string, number>
}

/** A key (status, skip reason, veto code) and its count. */
export interface FunnelCount {
  key: string
  count: number
}

/** Mirrors the backend's OpportunityFunnel (ADR-0063). */
export interface OpportunityFunnel {
  since: string | null
  steps: FunnelStep[]
  ideaEnds: FunnelCount[]
  firedButSkipped: FunnelCount[]
  readSkips: FunnelCount[]
  vetoes: FunnelCount[]
}

/** The two replay windows. */
export type ReplayWindow = 'AS_LIVED' | 'TO_EXPIRY'

/** Replay results under one exit rule. */
export interface ReplayStats {
  trades: number
  wins: number
  winRatePct: number | null
  averageR: number | null
  /** 95% range of the average, only with 10+ trades. */
  lowR: number | null
  highR: number | null
  totalR: number
  netPointsBySymbol: Record<string, number>
}

/** What happened to the ideas in one window. */
export interface ReplayWindowSummary {
  window: ReplayWindow
  ideas: number
  noData: number
  notTriggered: number
  stoppedFirst: number
  chased: number
  stillOpen: number
  tp1Rule: ReplayStats
  planRule: ReplayStats
}

/** Plan-rule results for one group of ideas. */
export interface ReplaySplit {
  key: string
  ideas: number
  trades: number
  winRatePct: number | null
  averageR: number | null
  totalR: number
}

/** Mirrors the backend's MapReplayReport (ADR-0063). */
export interface MapReplayReport {
  since: string
  ranAt: string
  days: number
  windows: ReplayWindowSummary[]
  bySymbol: ReplaySplit[]
  bySetup: ReplaySplit[]
  byConviction: ReplaySplit[]
  /** To-expiry results, grouped by how the idea ended live. */
  byLiveEnd: ReplaySplit[]
  timeStopMinutes: number
  maxHoldHours: number
}

/** Where one path from a candle close ended (R11, ADR-0082). */
export type CloseStage =
  | 'NOT_READ'
  | 'PASSED'
  | 'READ_FAILED'
  | 'WAITING'
  | 'EXPIRED'
  | 'REPLACED'
  | 'NOT_CHECKED'
  | 'PAPER'
  | 'VETOED'
  | 'SEND_FAILED'
  | 'SENT'
  | 'NOT_FILLED'
  | 'FILLED'

/** One path from a close: its own read, or a trade-map idea it armed. */
export interface CloseTracePath {
  kind: 'READ' | 'IDEA'
  ideaId: number | null
  stage: CloseStage
  /** Reason code, veto codes (comma separated) or plain detail. */
  reason: string | null
  /** Seconds from the candle close to this stage, or null when unknown or still waiting. */
  secondsFromClose: number | null
}

/** What became of one candle close (R11, ADR-0082). */
export interface CloseTrace {
  decisionId: number
  symbol: string
  timeframe: string
  closedAt: string
  decidedAt: string
  /** Seconds from the close to the stored read. */
  readSeconds: number
  aiLatencyMs: number | null
  /** SIGNAL or the skip reason code. */
  result: string
  detail: string | null
  paths: CloseTracePath[]
}

/** One side's results in the AI vs code baseline report (R16). */
export interface BaselineScore {
  setups: number
  scored: number
  wins: number
  losses: number
  /** Sum of results in R, 2 decimals. */
  totalR: number
  averageR: number
  /** Still open, without data, or invalid: counted, not scored. */
  unscored: number
}

/** The AI against the code's own chart reading on the same closes (GET /reports/ai-baseline). */
export interface BaselineComparison {
  from: string
  to: string
  closesAsked: number
  stances: Partial<Record<'ENTER' | 'WAIT' | 'REJECT', number>>
  aiUnavailable: number
  agreement: {
    bothSameSide: number
    oppositeSides: number
    aiOnly: number
    codeOnlyAiWaited: number
    codeOnlyAiRejected: number
    neither: number
  }
  ai: BaselineScore
  code: BaselineScore
  latency: { calls: number; medianMillis: number; p90Millis: number; maxMillis: number }
  promptVersions: Record<string, number>
  holdBars: number
  truncated: boolean
  assumptions: string
}
