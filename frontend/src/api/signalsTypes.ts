/** Candle sizes a trader can choose for signals (ADR-0025). */
export type SignalTimeframe = '15m' | '1h' | '4h'

/** One instrument's signal candle size. */
export interface TimeframeRow {
  symbol: string
  timeframe: SignalTimeframe
  /** False while the default applies. */
  chosen: boolean
  changedAt: string | null
}

/** GET /api/v1/signals/timeframes: every instrument's choice and what a day costs in AI. */
export interface SignalTimeframes {
  choices: SignalTimeframe[]
  instruments: TimeframeRow[]
  /** AI checks a full day needs with these choices. */
  aiCallsNeeded: number
  aiDollarsPerDay: number
  aiSpentToday: number
  aiCostPerCall: number
  aiDailyCostEstimate: number
}

/** Totals of one group of replayed setups. Points are price points before fees. */
export interface TargetCheckRow {
  /** Candle size; null for the AI's real signals. */
  timeframe: SignalTimeframe | null
  setups: number
  reachedTarget: number
  stoppedFirst: number
  timedOut: number
  notFilled: number
  hitRatePct: number | null
  averageResultPoints: number | null
  medianStopPoints: number | null
  medianMinutesToTarget: number | null
  t1HitRatePct: number | null
  medianT1Points: number | null
}

/** GET /api/v1/signals/target-check: how often a point target came before the stop. */
export interface TargetCheck {
  symbol: string
  points: number
  from: string
  to: string
  trendSetups: TargetCheckRow[]
  signals: TargetCheckRow
}
