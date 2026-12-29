/** A trading mood's key (ADR-0132). */
export type MoodKey = 'CALM' | 'BALANCED' | 'BOLD'

/**
 * What a trade really risks, in percent of the balance as decimal strings. The limit can be higher
 * than any trade reaches, because a trade never risks more than its signal asks for (ADR-0127).
 */
export interface MoodRisk {
  /** The risk per trade limit in Settings › Discipline. */
  limit: string
  /** The most an A+ setup risks. */
  bestSetup: string
  /** The most any other setup risks. */
  otherSetups: string
}

/** One limit a mood would change. */
export interface MoodChange {
  /** The limit's key, as in GET /api/v1/discipline. */
  key: string
  from: string
  to: string
  /** Stricter applies now, looser at the reset; or a waiting looser value is dropped. */
  effect: 'NOW' | 'AT_RESET' | 'WITHDRAWS_WAITING'
}

/** One mood with what picking it would change. */
export interface Mood {
  key: MoodKey
  title: string
  line: string
  risk: MoodRisk
  /** Empty when this mood is already picked. */
  changes: MoodChange[]
}

/** GET/PUT /api/v1/discipline/mood. */
export interface TradingMoods {
  /** The mood the limits add up to, or null for the trader's own mix. */
  current: MoodKey | null
  /** Part of the current mood only starts at the next reset. */
  waiting: boolean
  /** With the limits in force now. */
  risk: MoodRisk
  moods: Mood[]
  nextReset: string
}
