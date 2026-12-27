import type { Venue } from './venueApi'
import type { TradingStyle } from './signalsTypes'

/** Trading styles, shared with the autopilot's style picker (ADR-0029). */
export type { TradingStyle }

/** Setup families a found strategy can trade (ADR-0029). */
export type SetupFamily =
  'TREND_PULLBACK' | 'BREAKOUT' | 'EMA_CROSS' | 'MEAN_REVERSION' | 'SWEEP_RECLAIM' | 'TREND_DIP'

/** How a strategy did on the months it never saw while it was chosen. */
export type Verdict = 'HELD_UP' | 'PROMISING' | 'FAILED'

/** Where a search is. */
export type SearchStatus = 'RUNNING' | 'DONE' | 'FAILED'

/** What to search; every field optional. */
export interface SearchRequest {
  symbols?: string[] | null
  years?: number | null
  styles?: TradingStyle[] | null
}

/** Results of research trades in one window, in R after fees. */
export interface SliceStats {
  trades: number
  wins: number
  winRatePct: number
  totalR: number
  avgR: number
  profitFactor: number | null
  maxDrawdownR: number
  longestLosingStreak: number
  returnPct: number
  maxDrawdownPct: number
}

/** One point of a running total in R. */
export interface CurvePoint {
  /** Epoch seconds. */
  t: number
  r: number
}

/** One strategy a search found. */
export interface CandidateResult {
  id: string
  symbol: string
  style: TradingStyle
  family: SetupFamily
  params: Record<string, number>
  timeframe: string
  stopPoints: number
  targetPoints: number
  breakEvenAtR: number
  timeStopBars: number
  training: SliceStats
  unseen: SliceStats
  recent: SliceStats
  profitableQuarters: number
  quarters: number
  verdict: Verdict
  curve: CurvePoint[]
  /** For a regime playbook part, the only market kind it trades in (ADR-0032). */
  regime?: PlaybookRegime | null
  /** In trending markets it only trades in the trend's direction. */
  withTrendOnly?: boolean
  /** Its results split by market kind; missing in searches made before playbooks. */
  byRegime?: RegimeSplit[] | null
  /** Realism and robustness checks (ADR-0067); missing in older searches. */
  robustness?: RobustnessReport | null
}

/** Codes of the checks a "held up" verdict needs (ADR-0067). */
export type CheckCode =
  | 'ENOUGH_TRADES'
  | 'UNSEEN_PROFIT'
  | 'STEADY_QUARTERS'
  | 'STEADY_TRAINING'
  | 'NOT_A_LUCKY_SETTING'
  | 'SURVIVES_HIGHER_COSTS'
  | 'CONFIDENT_EDGE'
  | 'BEATS_LUCK'

/** One check with its plain sentence. */
export interface RobustnessCheck {
  code: CheckCode
  passed: boolean
  detail: string
}

/** How far a strategy's replay can be trusted (ADR-0067). */
export interface RobustnessReport {
  profitableFolds: number
  folds: number
  neighbourAvgR: number | null
  stressFactor: number
  stressedUnseenAvgR: number
  edgeConfidencePct: number
  edgeLowAvgR: number
  /** 95th percentile drawdown over all trades in shuffled order, R. */
  worstLikelyDrawdownR: number
  /** Mean cost per unseen trade (fees, spread, slippage, funding), R. */
  avgCostR: number
  /**
   * How often the best of all tries would look this good by luck alone, 0-100 (ADR-0150); null with
   * too few trades, missing in older searches.
   */
  luckPct?: number | null
  checks: RobustnessCheck[]
}

/** Market kinds a playbook has a strategy slot for; choppy markets never trade. */
export type PlaybookRegime = 'TRENDING' | 'RANGING'

/** How a strategy did in one kind of market over the whole history. */
export interface RegimeSplit {
  market: 'TRENDING' | 'RANGING' | 'CHAOTIC'
  trades: number
  totalR: number
  avgR: number
  winRatePct: number
}

/**
 * A regime playbook (ADR-0032): a strategy for trending markets and one for sideways markets
 * (either may be missing: stand aside then), replayed together as one account.
 */
export interface PlaybookResult {
  id: string
  symbol: string
  style: TradingStyle
  timeframe: string
  trending: CandidateResult | null
  ranging: CandidateResult | null
  training: SliceStats
  unseen: SliceStats
  recent: SliceStats
  profitableQuarters: number
  quarters: number
  verdict: Verdict
  curve: CurvePoint[]
  /** Checks of the combination (ADR-0067); missing in older searches. */
  robustness?: RobustnessReport | null
}

/** Research history stored for one instrument and candle size. */
export interface HistoryCoverage {
  symbol: string
  timeframe: string
  candles: number
  from: string | null
  to: string | null
}

/** Training and unseen months of one instrument. */
export interface SearchWindow {
  symbol: string
  from: string
  split: string
  to: string
}

/** What a finished search found. */
export interface SearchResult {
  coverage: HistoryCoverage[]
  windows: SearchWindow[]
  tested: number
  candidates: CandidateResult[]
  durationMs: number
  /** Best playbook per instrument, style and candle size; missing in older searches. */
  playbooks?: PlaybookResult[] | null
}

/** One strategy search. */
export interface StrategySearch {
  id: number
  status: SearchStatus
  request: SearchRequest
  progress: string | null
  result: SearchResult | null
  /** Each strategy's and playbook's own name by id (ADR-0139). */
  names?: Record<string, string>
  error: string | null
  startedAt: string
  finishedAt: string | null
}

/** A strategy in use for one instrument and style. */
export interface AdoptedStrategy {
  id: number
  /** Its own name, for example "Copper Falcon"; a playbook's parts share one (ADR-0139). */
  name?: string | null
  symbol: string
  style: TradingStyle
  family: SetupFamily
  timeframe: string
  params: Record<string, number>
  stopPoints: number
  targetPoints: number
  breakEvenAtR: number
  timeStopBars: number
  candidateId: string
  adoptedAt: string
  /** Market kind of a playbook part; null for a single strategy. */
  regime: PlaybookRegime | null
  withTrendOnly: boolean
  /** The playbook it is part of; null for a single strategy. */
  playbookId: string | null
}

/** Practice trades of a strategy on trial, after costs; for a playbook, all its parts together. */
export interface Practice {
  open: number
  closed: number
  wins: number
  /** Finished trades only, in R (the amount risked on one trade). */
  totalR: number
}

/** How the trial of a new strategy is going: it practises before it places orders (ADR-0148). */
export interface StrategyTrial {
  /** From 1 to {@link days}. */
  day: number
  days: number
  /** When it may start trading at the earliest. */
  endsAt: string
  practice: Practice
  /** The days are over, but practice lost too much, so it keeps practising. */
  extended: boolean
}

/** What a strategy in use did live: its newest check and its real trades (ADR-0136). */
export interface StrategyLive {
  adoptedStrategyId: number
  symbol: string
  style: TradingStyle
  /** Null before the first check since the app started. */
  checkedAt: string | null
  note: string | null
  /** The Delta account the trades below were on: the one in use. Missing from an older server. */
  venue?: Venue
  /** Trades entering or running now. */
  open: number
  closed: number
  wins: number
  /** Dollars after fees, finished trades only. */
  pnl: number
  /** Null or missing when it is not on trial. */
  trial?: StrategyTrial | null
}

/** Who found a trade: the AI itself, a strategy the trader adopted, or a fixed rule of the app. */
export type RecordSource = 'AI' | 'ADOPTED' | 'FIXED_RULE'

/** What one strategy's own closed trades came to on one market and trade type (ADR-0139). */
export interface StrategyRecord {
  name: string
  source: RecordSource
  symbol: string
  /** Null for old trades whose type cannot be told. */
  style: TradingStyle | null
  /** Closed trades. */
  trades: number
  wins: number
  /** Dollars after fees. */
  pnl: number
}

/** How an adopted strategy is doing on the newest months (ADR-0067). */
export type HealthStatus = 'HEALTHY' | 'QUIET' | 'WEAKENING' | 'BROKEN'

/** What the daily check did about it. */
export type HealthAction = 'NONE' | 'REPLACED' | 'RETIRED' | 'SUGGESTED'

/** One daily health check of one adopted strategy. */
export interface StrategyHealth {
  id: number
  adoptedStrategyId: number
  symbol: string
  style: TradingStyle
  checkedAt: string
  status: HealthStatus
  action: HealthAction
  report: {
    description: string
    last30: SliceStats
    last90: SliceStats
    expectedAvgR: number | null
    expectedWorstDrawdownR: number | null
    reason: string
    outcome: string | null
  }
  replacementId: number | null
  searchId: number | null
}

/** Newest check of each adopted strategy and the newest replacements and stops. */
export interface StrategyHealthOverview {
  latest: StrategyHealth[]
  actions: StrategyHealth[]
  autoAdapt: boolean
}
