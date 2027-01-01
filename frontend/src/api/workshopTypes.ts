import type { CurvePoint, TradingStyle, Verdict } from './researchTypes'

/** Answers of the strategy tools every broker account shares (ADR-0201). */

/** One strategy in words. */
export interface StrategyCard {
  id: string
  market: string
  type: TradingStyle
  name: string
  kind: string
  candle: string
  entry: string
  exit: string
}

/** One market of an account. */
export interface WorkshopMarket {
  key: string
  name: string
}

/** A strategy that trades in one place. `since` is null for the account's own rule. */
export interface StrategyInPlace {
  card: StrategyCard
  pastTest: string
  since: string | null
}

/** One market and trade type: the account's own rule, and what the trader picked instead. */
export interface StrategySlot {
  market: string
  type: TradingStyle
  builtIn: StrategyInPlace | null
  picked: StrategyInPlace | null
}

/** Trades of one stretch of time. Results are shares of the money at risk, after costs. */
export interface StrategySlice {
  trades: number
  won: number
  average: number
  total: number
  worstDip: number
}

/** One check behind a verdict. */
export interface StrategyCheck {
  code: string
  passed: boolean
  detail: string
}

/** A strategy a search found. */
export interface StrategyFinding {
  card: StrategyCard
  verdict: Verdict
  from: string
  split: string
  to: string
  older: StrategySlice
  unseen: StrategySlice
  luckPct: number | null
  checks: StrategyCheck[]
  curve: CurvePoint[]
}

/** Everything the Strategies page of an account shows. */
export interface AccountStrategies {
  markets: WorkshopMarket[]
  slots: StrategySlot[]
  search: {
    status: 'RUNNING' | 'DONE' | 'FAILED'
    progress: string
    startedAt: string
    finishedAt: string | null
  } | null
  found: {
    at: string
    report: { tried: number; from: string; to: string; findings: StrategyFinding[] }
  } | null
}

/** Where a league member stands. */
export type LeagueLevel = 'PROVEN' | 'AHEAD' | 'STARTING' | 'BEHIND' | 'OUT'

/** One league member. */
export interface LeagueRow {
  id: number
  card: StrategyCard
  level: LeagueLevel
  trading: boolean
  joinedAt: string
  leftAt: string | null
  result: StrategySlice
  money: number
  luckPct: number | null
  curve: CurvePoint[]
}

/** The league of one account. */
export interface StrategyLeague {
  markets: WorkshopMarket[]
  stake: { currency: 'INR' | 'USD'; start: number; perTrade: number }
  enoughTrades: number
  maxLuckPct: number
  picks: boolean
  rows: LeagueRow[]
}
