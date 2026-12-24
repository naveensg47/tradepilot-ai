/**
 * Shapes of GET /api/v1/reports/day-replay (ADR-0066). They mirror the Java records in
 * backend/modules/backtest/dayreplay. Times are ISO strings, candle times epoch seconds.
 */

/** One candle of the day. */
export interface ReplayBar {
  time: number
  open: number
  high: number
  low: number
  close: number
}

/** One trade-map plan (a stored ready trade). */
export interface ReplayPlan {
  id: number
  symbol: string
  direction: 'LONG' | 'SHORT'
  setupType: string
  /** Plain name of the strategy (ADR-0129); absent from older servers. */
  strategy?: string | null
  conviction: number
  trigger: number
  stop: number
  target1: number
  target2: number
  target3: number
  atr: number
  reason: string
  createdAt: string
  expiresAt: string
  /** WAITING, FIRED, EXPIRED, REPLACED or STOPPED_OUT_FIRST. */
  status: string
  closedAt: string | null
  closedDetail: string | null
  reEntry: boolean
}

/** A plan with what it would have done if left to run to its expiry. */
export interface ReplayPlanView {
  shadow?: {
    state:
      | 'RETEST'
      | 'PENDING'
      | 'DATA_GAP'
      | 'AMBIGUOUS'
      | 'STOP_SEEN'
      | 'TARGET_SEEN'
      | 'NO_FULL_MINUTE'
      | 'NO_CONFIRMED_RETEST'
    observedAt: string
    close: number | null
  } | null
  plan: ReplayPlan
  /** WIN, LOSS, NOT_TRIGGERED, STOPPED_FIRST, CHASED, STILL_OPEN or NO_DATA; null when unknown. */
  whatIf: string | null
  /** Result in R after costs, or null. */
  whatIfR: number | null
}

/** One of the account's trades that day. Money and prices are decimal strings. */
export interface ReplayTrade {
  id: number
  direction: 'LONG' | 'SHORT'
  status: string
  plannedEntry: string
  entryPrice: string | null
  stopPrice: string
  exitPrice: string | null
  pnl: string | null
  exitReason: string | null
  createdAt: string
  openedAt: string | null
  closedAt: string | null
  planId: number | null
}

/** Kinds of moment in the day. */
export type ReplayEventKind =
  'PLAN' | 'TRIGGER' | 'PLAN_ENDED' | 'ENTRY' | 'ENTRY_MISSED' | 'TARGET' | 'EXIT'

/** One moment of the day, in plain words. */
export interface ReplayEvent {
  at: string
  kind: ReplayEventKind
  price: number | null
  text: string
  planId: number | null
  tradeId: number | null
}

/** The whole day. */
export interface DayReplay {
  symbol: string
  /** yyyy-MM-dd in the trader's zone. */
  date: string
  zone: string
  from: string
  to: string
  /** 1m, or 5m when 1-minute history was not available. */
  candleSize: string
  candles: ReplayBar[]
  plans: ReplayPlanView[]
  trades: ReplayTrade[]
  events: ReplayEvent[]
  note: string | null
}

/**
 * One plan of the day next to what was actually done with it (R17,
 * GET /api/v1/reports/day-replay/compare). R is measured from the plan's stop, before fees.
 */
export interface PlanComparison {
  planId: number
  direction: 'LONG' | 'SHORT'
  /** How the plan ended: WAITING, FIRED, EXPIRED, REPLACED or STOPPED_OUT_FIRST. */
  planStatus: string
  /** What the plan would have done if left to run (a WHAT_IF label key), or null. */
  hypothetical: string | null
  hypotheticalR: number | null
  /** The trade it led to, or null when no trade came from it. */
  tradeId: number | null
  tradeStatus: string | null
  /** The trade's result in R from the plan's stop, or null while open or unfilled. */
  actualR: number | null
  /** The trade's money result as a decimal string, or null. */
  actualPnl: string | null
}
