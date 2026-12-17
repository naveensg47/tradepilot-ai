/** A follow-through or reversal after a news spike (ADR-0078), with code's suggested plan. */
export interface AfterNewsSetup {
  kind: 'FOLLOW_THROUGH' | 'REVERSAL'
  direction: 'LONG' | 'SHORT'
  headline: string
  at: string
  entry: number
  stop: number
  target1: number
  target2: number
}

/** Where a release stands. */
export type AfterNewsPhase = 'WAITING' | 'SPIKE' | 'WATCHING' | 'DONE'

/** One high-impact release for one instrument (ADR-0078). */
export interface AfterNewsRelease {
  symbol: string
  event: string
  releasedAt: string
  spikeEndsAt: string
  windowEndsAt: string
  /** The earliest time a trade may start: the later of the spike's close and the trader's pause. */
  tradesFrom: string
  phase: AfterNewsPhase
  spikeHigh: number | null
  spikeLow: number | null
  /** Whether the spike was big enough to trade after; null until it closes. */
  moved: boolean | null
  setups: AfterNewsSetup[]
}

/** GET /api/v1/autopilot/after-news. */
export interface AfterNewsResponse {
  enabled: boolean
  windowMinutes: number
  pauseAfterMinutes: number
  releases: AfterNewsRelease[]
}
