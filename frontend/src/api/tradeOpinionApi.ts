import { getAuthJson } from './http'

/** What the AI thinks of a trade a fixed rule took (ADR-0175). It never changes the trade. */
export interface TradeOpinion {
  /** True while the AI will still be asked (again). */
  waiting: boolean
  /** When it was asked last; null when never. */
  givenAt: string | null
  /** Null without an opinion. */
  verdict: 'AGREES' | 'UNSURE' | 'DISAGREES' | null
  inFavour: string | null
  against: string | null
  watch: string | null
  /** Why the AI could not answer; null when it did. */
  unavailable: string | null
}

/** The AI's opinion on the trade made from a decision. */
export function fetchTradeOpinion(decisionId: number): Promise<TradeOpinion> {
  return getAuthJson<TradeOpinion>(`/api/v1/autopilot/trade-opinions/${decisionId}`)
}
