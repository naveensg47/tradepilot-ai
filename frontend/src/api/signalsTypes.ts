import type { BigPictureTrend } from './insightsTypes'
import type { StrategyBasis } from './strategyTypes'

/** Candle sizes signals and the target check can use (ADR-0025, ADR-0029). */
export type SignalTimeframe = '5m' | '15m' | '1h' | '4h'

/** How the trader wants to trade an instrument (ADR-0029). */
export type TradingStyle = 'SCALP' | 'INTRADAY' | 'SWING'

/** One style and its rules. */
export interface StyleOption {
  name: TradingStyle
  timeframe: SignalTimeframe
  minRewardToRisk: number
  minConviction: number
}

/** One instrument's style. */
export interface StyleRow {
  symbol: string
  style: TradingStyle
  timeframe: SignalTimeframe
  /** First target in price points with this style; null for targets in multiples of the risk. */
  targetPoints: number | null
  /** The Scalp point target of this instrument, shown on the Scalp option. */
  scalpTargetPoints: number | null
  /** Why this market takes no scalps (ADR-0193); null when it does, absent from older servers. */
  scalpsOff?: string | null
  /** False while the default applies. */
  chosen: boolean
  changedAt: string | null
}

/** GET /api/v1/signals/styles: the styles and every instrument's choice. */
export interface TradingStyles {
  styles: StyleOption[]
  instruments: StyleRow[]
  aiDollarsPerDay: number
  aiSpentToday: number
  aiCostPerCall: number
}

/** Entry, stop and targets of a plan, rounded to the tick size. */
export interface PlanLevels {
  entry: number
  stop: number
  target1: number
  target2: number
  target3: number
  riskPerUnit: number
  rewardToRisk: number
  opposingLevel: number | null
}

/** The AI's verdict as "Analyse now" returns it. */
export interface AnalysisVerdict {
  trade: boolean
  direction: 'LONG' | 'SHORT' | null
  setupType: string
  conviction: number
  invalidation: string
  reasoning: string
  keyFactors: string[]
  summary: string | null
}

/** POST /api/v1/signals/analyse/{symbol}: a live look at one instrument (ADR-0029). */
export interface LiveAnalysis {
  symbol: string
  style: TradingStyle
  timeframe: SignalTimeframe
  candleOpenTime: string
  analysedAt: string
  regime: string
  regimeReason: string
  /** TRADE: the autopilot would take it; WATCH: a plan held back; STAY_OUT: nothing to do. */
  verdict: 'TRADE' | 'WATCH' | 'STAY_OUT'
  reason: string
  setupType: string | null
  setupReason: string | null
  direction: 'LONG' | 'SHORT' | null
  levels: PlanLevels | null
  ai: AnalysisVerdict | null
  aiUnavailable: string | null
  /** The 1 hour and 4 hour trends (ADR-0033); null when they could not be read. */
  bigPicture?: BigPictureReading | null
  /** The strategy behind the plan (ADR-0129); null when there is no plan. */
  strategy?: Pick<StrategyBasis, 'name' | 'meaning'> | null
}

/** One bigger candle size's trend, read from EMA 20 and EMA 50 (ADR-0033). */
export interface BigPictureFrame {
  timeframe: string
  trend: BigPictureTrend
  close: number
  fastEma: number
  slowEma: number
  candles: number
}

/** The bigger trend around a trade: each size and what they add up to. */
export interface BigPictureReading {
  overall: BigPictureTrend
  frames: BigPictureFrame[]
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

/**
 * The signal policy in effect (U11, GET /api/v1/signals/policy). Read only: it comes from the
 * server's settings file.
 */
export interface SignalPolicy {
  aiReads: {
    enabled: boolean
    symbols: string[]
    everyMinutes: number
    fastEveryMinutes: number
    /** Names of the faster windows, for example "London open". */
    fastWindows: string[]
    /** Markets read on their own gap outside the fast windows. */
    everyMinutesBySymbol: Record<string, number>
  }
  setupQuality: {
    enabled: boolean
    minConviction: number
    minScore: number
    needBigPicture: boolean
    /** Percent of the per-trade risk a standard (weaker) setup gets. */
    standardSharePct: number
  }
}
