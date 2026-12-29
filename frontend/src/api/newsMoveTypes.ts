/** What was seen at one Fed, inflation or jobs release (ADR-0168). */
export interface NewsMoveReading {
  releasedAt: string
  kind: string
  label: string
  /** Gold's move in the first 5 seconds, in percent; null when no price could be read. */
  movePct: number | null
  /** A trade was passed on to the safety checks. */
  traded: boolean
  note: string
}

/** GET /api/v1/autopilot/news-move: the switch, the results and the newest releases. */
export interface NewsMove {
  enabled: boolean
  /** They switched themselves off because they lost too much. */
  parkedItself: boolean
  /** Closed trades so far. */
  closed: number
  /** Closed trades that made money after fees. */
  won: number
  /** Profit or loss after fees, in dollars. */
  money: number
  /** The same, in multiples of what one trade risks. */
  resultR: number
  /** Losses, in multiples of a trade's risk, that park them. */
  parkAtR: number
  /** Closed trades after which to decide whether to keep them. */
  reviewAfter: number
  readings: NewsMoveReading[]
}
