import type { TradingStyle } from './signalsTypes'

/** Where a backtest's trade ideas come from (ADR-0027). Neither makes an AI call. */
export type BacktestSource = 'CODE_RULES' | 'RECORDED_AI'

/** Why a simulated trade ended. */
export type BacktestExitReason =
  | 'STOP_LOSS'
  | 'TAKE_PROFIT'
  | 'BREAK_EVEN'
  | 'TRAILING_STOP'
  | 'TIME_STOP'
  | 'EARLY_EXIT'
  | 'END_OF_TEST'

/** "What if" changes to the live rules; a missing value keeps the live one. */
export interface StrategyOverrides {
  riskPct?: number | null
  minRewardToRisk?: number | null
  partialFraction?: number | null
  trailAtrMultiple?: number | null
  timeStopBars?: number | null
  maxTradesPerDay?: number | null
  dailyLossPct?: number | null
}

/** What to test. */
export interface BacktestRequest {
  symbol: string
  /** Trading style to test (ADR-0029); the instrument's current style when omitted. */
  style?: TradingStyle
  /** Candle size; the style's own when omitted. */
  timeframe?: string
  days?: number
  source?: BacktestSource
  startingEquity?: number
  overrides?: StrategyOverrides
}

/** Headline numbers, all after fees. */
export interface BacktestMetrics {
  trades: number
  wins: number
  losses: number
  winRatePct: number | null
  startingEquity: number
  endingEquity: number
  netPnl: number
  fees: number
  returnPct: number
  maxDrawdownPct: number
  profitFactor: number | null
  averageR: number | null
  bestTrade: number | null
  worstTrade: number | null
  longestLosingStreak: number
  exitReasons: Partial<Record<BacktestExitReason, number>>
}

/** One simulated trade. */
export interface BacktestTrade {
  direction: 'LONG' | 'SHORT'
  signalAt: string
  openedAt: string
  entry: number
  contracts: number
  stop: number
  target1: number
  takeProfit: number
  riskPct: number
  riskAmount: number
  target1At: string | null
  closedAt: string
  exitPrice: number
  exitReason: BacktestExitReason
  fees: number
  pnl: number
  rMultiple: number
}

/** The balance after a trade. */
export interface EquityPoint {
  at: string
  equity: number
}

/** Trades, balance curve and why ideas were skipped. */
export interface BacktestResult {
  metrics: BacktestMetrics
  trades: BacktestTrade[]
  equityCurve: EquityPoint[]
  ideas: number
  skipped: Record<string, number>
  notFilled: number
}

/** One past run, without its trades. */
export interface BacktestSummary {
  id: number
  symbol: string
  timeframe: string
  source: BacktestSource
  from: string
  to: string
  startingEquity: number
  strategyVersionId: number
  overrides: StrategyOverrides | null
  metrics: BacktestMetrics
  durationMs: number
  createdAt: string
}

/** Every rule that decides a trade. */
export interface StrategyConfig {
  promptVersion: string
  minConviction: number
  minRewardToRisk: number
  maxRewardToRisk: number
  stopBufferAtr: number
  minStopAtr: number
  maxStopAtr: number
  openRoomAtr: number
  partialFraction: number
  breakEvenBufferPct: number
  trailAtrMultiple: number
  minStopGapAtr: number
  timeStopBars: number
  riskPct: number
  maxLeverage: number
  dailyLossPct: number
  maxTradesPerDay: number
  lossStreak: number
  cooldownMinutes: number
  blackoutBeforeMinutes: number
  blackoutAfterMinutes: number
  /** Trading style the rules come from (ADR-0029). */
  style: TradingStyle
  /** First target in price points (Scalp), or null for targets in multiples of the risk. */
  targetPoints: number | null
}

/** A stored rule set. */
export interface StrategyVersion {
  id: number
  fingerprint: string
  config: StrategyConfig
  createdAt: string
}

/** One run with every trade and its rules. */
export interface BacktestDetail {
  summary: BacktestSummary
  result: BacktestResult
  strategy: StrategyVersion | null
}
