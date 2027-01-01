import type { Trade, TradingMode } from './autopilotTypes'
import type { TradeType } from './autopilotTypes'

/**
 * Shapes returned by /api/v1/insights. They mirror the Java records DecisionSummaryView and
 * DecisionDetailView in backend/modules/api/insights.
 */
import type { MarketContext, MarketNews } from './types'
import type { StrategyBasis } from './strategyTypes'

/** Whether a candle close produced a signal or was skipped. */
export type DecisionOutcome = 'SIGNAL' | 'SKIPPED'

/** Market regime label from the code classifier (ADR-0015). */
export type MarketRegime = 'TRENDING_UP' | 'TRENDING_DOWN' | 'RANGING' | 'CHAOTIC'

/** Trade direction. */
export type TradeDirection = 'LONG' | 'SHORT'

/** One decision in the list. Prices are decimal strings; levels are present only for signals. */
export interface DecisionSummary {
  /** Duration of the recorded AI call only. Absent on older responses. */
  aiLatencyMillis?: number | null
  /** The strategy it is based on and why (ADR-0129); absent from older servers and when unknown. */
  strategy?: StrategyBasis | null
  id: number
  symbol: string
  timeframe: string
  candleOpenTime: string
  decidedAt: string
  outcome: DecisionOutcome
  regime: MarketRegime | null
  /** Why it was skipped, for example REGIME_CHAOTIC, NO_SETUP, LOW_REWARD_TO_RISK. */
  skipReason: string | null
  /** Claude's reasoning, or the skip detail when the AI was not asked. */
  headline: string | null
  direction: TradeDirection | null
  conviction: number | null
  entry: string | null
  stop: string | null
  target1: string | null
  target2: string | null
  target3: string | null
  rewardToRisk: string | null
  /** Tracker state of a signal's paper trade (ADR-0019); null for a skip. */
  signalStatus: SignalStatus | null
  /** Result in R once the paper trade closed. */
  resultR: string | null
  /**
   * The AI's one-sentence plain-language summary (prompt setup-judge-v2). Null when the AI was not
   * asked or for decisions made before v2.
   */
  aiSummary: string | null
  /** Money won or lost on the reference account once the paper trade closed. */
  resultUsd: string | null
  /** Pre-trade checklist score 0-100 of a signal (Phase 2b); null for a skip or older signals. */
  checklistScore?: number | null
  /** The score as one line, for example "Score 78 · trend ✓ R:R ✓ … news n/a". */
  checklistLine?: string | null
  /** The 1 hour and 4 hour trends together (ADR-0033); null before they were recorded. */
  bigPicture?: BigPictureTrend | null
  /** Each bigger candle size's trend, for example "1h up, 4h down". */
  bigPictureDetail?: string | null
  /** Price the paper trade ended at; null while it runs or when it never got in. */
  paperExit?: string | null
  /** Your own account's order from this signal; null when there was none. */
  trade?: DecisionTrade | null
  /** What the safety checks said for your account; null when never checked or from older servers. */
  check?: DecisionCheck | null
}

/** The safety checks' answer on a signal (DecisionCheckView). */
export interface DecisionCheck {
  /** True when nothing stopped it. */
  allowed: boolean
  /** Where allowed trades went at that moment. */
  mode: TradingMode
  /** Code of every rule that stopped it, for example ALREADY_IN_TRADE. */
  vetoes: string[]
}

/**
 * Your own order made from a signal, with the prices Delta really filled it at (DecisionTradeView).
 * Never mix it up with the paper result of the same signal.
 */
export type DecisionTrade = Pick<
  Trade,
  | 'id'
  | 'status'
  | 'contracts'
  | 'filledContracts'
  | 'entryPrice'
  | 'exitPrice'
  | 'fees'
  | 'pnl'
  | 'exitReason'
  | 'note'
  | 'closedAt'
  | 'venue'
>

/** Which way the bigger trend goes (ADR-0033). */
export type BigPictureTrend = 'UP' | 'DOWN' | 'MIXED'

/** Result of one checklist item. */
export type CheckStatus = 'PASS' | 'PARTIAL' | 'FAIL' | 'NA'

/** One item of a signal's pre-trade checklist (ChecklistView.ItemView). */
export interface ChecklistItem {
  /** Item code, for example REWARD_TO_RISK. */
  item: string
  /** Short name, for example "R:R". */
  label: string
  weight: number
  status: CheckStatus
  /** Plain explanation, for example "Can win 2.4× the risk (2 wanted)". */
  detail: string
}

/** A signal's pre-trade checklist (ADR-0020). */
export interface Checklist {
  score: number
  line: string
  items: ChecklistItem[]
}

/** Where a signal's paper trade stands: waiting, active, or one of the closed states. */
export type SignalStatus = 'NEW' | 'ACTIVE' | 'EXPIRED' | 'STOPPED' | 'TARGET_HIT' | 'TIMED_OUT'

/** One step of a signal's paper trade (TrackerEventView). */
export interface TrackerEvent {
  type: 'ACTIVATED' | 'TARGET1' | 'TARGET2' | 'TARGET3' | 'STOPPED' | 'EXPIRED' | 'TIMED_OUT'
  price: string
  at: string
  /** LIVE from streamed prices, CANDLE_REPLAY when rebuilt after downtime. */
  source: 'LIVE' | 'CANDLE_REPLAY'
}

/** The indicator snapshot the decision used (IndicatorSnapshot); plain floats, display only. */
export interface IndicatorSnapshot {
  close: number
  ema20: number
  ema50: number
  ema200: number
  ema50SlopePct: number
  rsi14: number
  macd: number
  macdSignal: number
  macdHistogram: number
  adx14: number
  plusDi14: number
  minusDi14: number
  atr14: number
  atrPct: number
  atrPercentile: number
  bbWidth: number
  bbWidthPercentile: number
  bbPercentB: number
  volumeRatio: number
  swingHigh: number
  swingLow: number
  rangeAtr: number
  gapAtr: number
}

/** What Claude answered (SetupJudgement). It never contains prices for entry, stop or size. */
export interface SetupJudgement {
  trade: boolean
  direction: TradeDirection | null
  setupType: string | null
  conviction: number
  invalidation: string | null
  reasoning: string
  keyFactors: string[]
  /** One jargon-free sentence for everyday traders; null before prompt setup-judge-v2. */
  summary: string | null
}

/** Model, tokens and latency of the AI call (AiCallInfo). */
export interface AiCallInfo {
  model: string
  inputTokens: number
  outputTokens: number
  latencyMillis: number
}

/** Levels and size computed by code for a signal (PlanView). */
export interface TradePlan {
  direction: TradeDirection
  setupType: string
  entry: string
  stop: string
  target1: string
  target2: string
  target3: string
  riskPerUnit: string
  rewardToRisk: string
  opposingLevel: string | null
  contracts: number
  riskAmount: string
  notional: string
  leverage: string
  referenceEquity: string
  status: SignalStatus
  bestTarget: number
  activatedAt: string | null
  closedAt: string | null
  exitPrice: string | null
  resultR: string | null
  maxFavourableR: string | null
  maxAdverseR: string | null
  /** Id of the adopted strategy that made this plan (ADR-0031), null for the style's own rules. */
  adoptedStrategy: string | null
}

/** Everything about one decision (DecisionDetailView). */
export interface DecisionDetail {
  summary: DecisionSummary
  regimeReason: string | null
  skipDetail: string | null
  closePrice: string
  indicators: IndicatorSnapshot | null
  context: MarketContext | null
  judgement: SetupJudgement | null
  ai: AiCallInfo | null
  promptVersion: string | null
  plan: TradePlan | null
  /** Steps of the signal's paper trade, oldest first; empty for a skip. */
  tracker: TrackerEvent[]
  /** The signal's pre-trade checklist; null for a skip or a signal made before Phase 2b. */
  checklist?: Checklist | null
  /** Headlines, Fear and Greed and upcoming events the AI read (Phase 3b); null when none. */
  news?: MarketNews | null
  /** What the chart showed (ADR-0035): structure and key levels; null for older decisions. */
  priceAction?: PriceActionSnapshot | null
}

/** Kind of a key price level (backend LevelKind). */
export type LevelKind =
  | 'PREVIOUS_DAY_HIGH'
  | 'PREVIOUS_DAY_LOW'
  | 'TODAY_HIGH'
  | 'TODAY_LOW'
  | 'SWING_HIGH'
  | 'SWING_LOW'
  | 'ROUND_NUMBER'

/** A price where the market often turns or breaks (backend KeyLevel). */
export interface KeyLevel {
  price: number
  kind: LevelKind
}

/** Market structure (backend Structure). */
export type Structure = 'UP' | 'DOWN' | 'SIDEWAYS'

/**
 * The price-action read stored with a decision (backend PriceActionSnapshot, ADR-0035). Only the
 * fields the chart uses are typed strictly; the rest are kept loose so backend additions do not
 * break the page.
 */
export interface PriceActionSnapshot {
  structure: Structure | null
  lastSwingHigh: number
  lastSwingLow: number
  /** Key levels above the price, nearest first. */
  above: KeyLevel[]
  /** Key levels below the price, nearest first. */
  below: KeyLevel[]
  atr: number
  higherTimeframe: string | null
  higherStructure: Structure | null
}

/**
 * A trade the AI has planned but not entered yet: it fires when the price reaches the trigger
 * (GET /api/v1/insights/ready-trades). Prices are decimal strings; target2 and target3 are "0"
 * when the AI gave none.
 */
export interface ReadyTrade {
  /** Fixed levels from the research evaluator. Null boundary means no estimate at trigger. */
  shadowWindow?: {
    limit: string
    firstMinimum: string | null
    headroom: string | null
    boundary: string | null
  } | null
  context?: {
    triggerSense: 'AT_OR_ABOVE' | 'AT_OR_BELOW'
    priceAtArming: string
    chaseBoundary: string | null
    costPoints: string | null
    targetFloor: string | null
    netTargetPoints: string | null
    netRiskReward: string | null
  }
  id: number
  symbol: string
  direction: TradeDirection
  setupType: string
  /** 1 (low) to 5 (high). */
  conviction: number
  triggerPrice: string
  stopPrice: string
  target1: string
  target2: string
  target3: string
  /** The AI's reason in plain words. */
  reason: string
  /** Scalp, intraday or swing as the AI planned it (ADR-0114); absent on older ideas. */
  tradeType?: TradeType | null
  /** The strategy it is based on and why (ADR-0129); absent from older servers and when unknown. */
  strategy?: StrategyBasis | null
  createdAt: string
  expiresAt: string
  sourceDecisionId: number
}

/** How one call ended (backend CallResult). */
export type CallResult = 'WAITING' | 'LIVE' | 'MISSED' | 'WIN' | 'LOSS' | 'FLAT'

/** One call the autopilot made and what happened (GET /api/v1/insights/scorecard). */
export interface Prediction {
  decisionId: number
  symbol: string
  madeAt: string
  direction: 'LONG' | 'SHORT'
  setupType: string
  conviction: number
  entry: number
  stop: number
  target1: number
  target2: number
  target3: number
  /** TP1's distance from the entry, in points. */
  targetPoints: number
  /** The stop's distance from the entry, in points. */
  riskPoints: number
  result: CallResult
  /** Highest target reached, 0 to 3. */
  bestTarget: number
  /** Points kept (partial exits included); null until the call ends. */
  points: number | null
  /** Furthest move in the call's favour after the entry, in points. */
  bestMovePoints: number | null
  closedAt: string | null
}

/** Totals for one instrument, or "ALL". */
export interface ScoreLine {
  symbol: string
  calls: number
  waitingOrLive: number
  missed: number
  wins: number
  losses: number
  /** Null before any call has a result. */
  winRatePct: number | null
  tp1Hits: number
  tp2Hits: number
  tp3Hits: number
  pointsWon: number
  pointsLost: number
  netPoints: number
}

/** The prediction scorecard over a period. */
export interface Scorecard {
  since: string
  /** The "ALL" line first, then one per instrument. */
  lines: ScoreLine[]
  /** Newest first. */
  predictions: Prediction[]
  /** True when the period held more calls than one card reads: totals are partial (R09). */
  truncated?: boolean
  /** Version of the paper simulation rules, for example "paper-v2". */
  assumptionsVersion?: string
  /** Those rules in plain words. */
  assumptions?: string[]
  /** Calls left out because the AI gave the same idea twice at the same moment. */
  repeats?: number
}

/**
 * The nightly review of yesterday's calls with lessons for today (GET /api/v1/insights/daily-review).
 * netPoints is a decimal string; summary is null when the review was written without the AI.
 */
export interface DailyReview {
  /** The day reviewed, yyyy-MM-dd. */
  reviewDate: string
  /** Time zone of that day, for example "Asia/Kolkata". */
  zone: string
  calls: number
  wins: number
  losses: number
  netPoints: string
  summary: string | null
  lessons: string[]
  /** True when the lessons were written by the AI, false when by code rules. */
  lessonsByAi: boolean
  /** The full report as plain text, several lines. */
  report: string
  createdAt: string
}

/** Your verdict on one AI call. */
export type CallVerdict = 'GOOD' | 'BAD'

/**
 * Your thumbs up or down, and an optional note, on one AI call (ADR-0046). The AI reads it at its
 * next market read and in the nightly review.
 */
export interface CallFeedback {
  decisionId: number
  symbol: string
  readAt: string
  outcome: DecisionOutcome
  direction: TradeDirection | null
  setupType: string | null
  verdict: CallVerdict
  note: string | null
  updatedAt: string
}

/** What the AI expects price to do at a level (backend LevelBehaviour, ADR-0122). */
export type LevelBehaviour = 'TURN_BACK' | 'BREAK' | 'FAKE_BREAK'

/** One of the AI's level calls with how it turned out (LevelCallsView.CallView). */
export interface LevelCall {
  /** The read that made it. */
  decisionId: number
  madeAt: string
  level: string
  side: 'RESISTANCE' | 'SUPPORT'
  expect: LevelBehaviour
  /** The price expected next. */
  target: string
  /** Distance from the level to the target. */
  points: string
  /** Why, in one plain sentence. */
  reason: string
  result: 'WAITING' | 'AT_LEVEL' | 'RIGHT' | 'WRONG'
  settledAt: string | null
}

/** The AI's level calls on one instrument (LevelCallsView, ADR-0122). */
export interface LevelCalls {
  symbol: string
  days: number
  right: number
  decided: number
  /** Newest first. */
  open: LevelCall[]
  /** Finished calls, newest first. */
  past: LevelCall[]
}

/** A market that is closed now: the AI does not read it and no new trades start (ADR-0119). */
export interface MarketClosure {
  symbol: string
  reason: string
  /** The holiday that pauses it, or null for a weekend. */
  holiday: string | null
  /** When reads start again (ISO-8601), or null when it is not known. */
  reopensAt: string | null
}
