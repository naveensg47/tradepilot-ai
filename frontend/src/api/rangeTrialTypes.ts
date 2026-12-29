/** What the newest check of one market found (ADR-0146). */
export interface RangeTrialMarket {
  symbol: string
  /** Null before the first check. */
  note: string | null
}

/** The sideways trial's card: its switch, its own results and what parks it. */
export interface RangeTrial {
  enabled: boolean
  /** It switched itself off because it lost too much. */
  parkedItself: boolean
  /** Closed trades so far. */
  closed: number
  /** Closed trades that made money after fees. */
  won: number
  /** Profit or loss after fees, in dollars. */
  money: number
  /** The same, in multiples of what one trade risks. */
  resultR: number
  /** Trades running or waiting for their entry. */
  open: number
  /** Losses, in multiples of a trade's risk, that park it. */
  parkAtR: number
  /** Closed trades after which to decide whether to keep it. */
  reviewAfter: number
  markets: RangeTrialMarket[]
}
