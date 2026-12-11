import type { TradingStyle } from './signalsTypes'

/** Trading styles, shared with the autopilot's style picker (ADR-0029). */
export type { TradingStyle }

/** Setup families a found strategy can trade (ADR-0029). */
export type SetupFamily = 'TREND_PULLBACK' | 'BREAKOUT' | 'EMA_CROSS' | 'MEAN_REVERSION'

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
  error: string | null
  startedAt: string
  finishedAt: string | null
}

/** A strategy in use for one instrument and style. */
export interface AdoptedStrategy {
  id: number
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
