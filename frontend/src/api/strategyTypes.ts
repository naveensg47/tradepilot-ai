/** Where a trade idea came from (ADR-0129). */
export type StrategyOrigin = 'AI_READ' | 'AI_PLAN' | 'RE_ENTRY' | 'ADOPTED' | 'FIXED_RULE'

/**
 * What a taken, waiting or suggested trade is based on (ADR-0129). The backend writes the words, so
 * the screens and the phone alerts call a strategy the same thing.
 */
export interface StrategyBasis {
  /** The stored setup type, for example BREAK_RETEST. */
  code: string
  /** A few everyday words, for example "Break and retest". */
  name: string
  /** What the strategy waits for, in one sentence. */
  meaning: string
  origin: StrategyOrigin
  /** The origin in plain words, for example "AI market read". */
  originText: string
  /** Why this trade, in the AI's words; null when none was stored. */
  reason: string | null
}
