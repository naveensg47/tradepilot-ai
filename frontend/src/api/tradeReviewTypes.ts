import type { Venue } from './venueApi'

/** What the autopilot learned from its closed trades (ADR-0135). */
export interface TradeReviews {
  enabled: boolean
  days: number
  /** What keeps repeating, per market. */
  patterns: { symbol: string; text: string }[]
  /** One per closed trade, newest first. */
  reviews: TradeReview[]
}

/** The review of one closed trade. */
export interface TradeReview {
  tradeId: number
  symbol: string
  direction: 'LONG' | 'SHORT'
  closedAt: string
  pnl: string
  /** The Delta account the trade was on. Missing from an older server. */
  venue?: Venue
  /** False when only the measurements are there and the AI's words are still to come. */
  byAi: boolean
  /** Main cause in plain words, for example "stop too close". */
  cause: string | null
  wentRight: string | null
  wentWrong: string | null
  lesson: string | null
  unavailable: string | null
  /** Furthest for and against the trade while it was open, in points. */
  best: string | null
  worst: string | null
  /** What the price did after the exit; null until it was followed. */
  after: string | null
}
