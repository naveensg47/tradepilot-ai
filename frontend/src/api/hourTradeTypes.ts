/** The rules that trade at one hour of the day (ADR-0209). */
export type HourRule = 'GOLD_NIGHT_RETURN' | 'BITCOIN_OPEN_TURN' | 'BITCOIN_LATE_MORNING'

/** One finished day of a rule, worked out on real prices. */
export interface HourTradeDay {
  /** When it looked at its market. */
  at: string
  /** The move it saw, in percent. */
  movePct: number
  /** Its trade's side; null when the move was too small. */
  direction: 'LONG' | 'SHORT' | null
  /** The trade's result after costs, in percent of the price; null without a trade. */
  resultPct: number | null
}

/** One rule's practice on real prices. */
export interface HourTradeRule {
  rule: HourRule
  symbol: string
  /** It also places testnet orders. */
  ordersToo: boolean
  /** When it looks at its market next. */
  next: string
  /** Practice trades that count. */
  trades: number
  won: number
  /** Their results added up, in percent of the price. */
  totalPct: number
  /** Newest first; also days from before the first counted one. */
  latest: HourTradeDay[]
}

/** GET /api/v1/autopilot/hour-trades: the gold rule's switch and results, and all rules' practice. */
export interface HourTrades {
  /** The gold rule may place testnet orders. */
  enabled: boolean
  /** It switched itself off because it lost too much. */
  parkedItself: boolean
  /** Its closed testnet trades so far. */
  closed: number
  won: number
  /** Profit or loss of those after fees, in dollars. */
  money: number
  /** The same, in multiples of what one trade risks. */
  resultR: number
  /** What its newest check found; null before the first one. */
  note: string | null
  /** Losses, in multiples of a trade's risk, that park it. */
  parkAtR: number
  /** Practice trades after which a rule's results are worth a decision. */
  reviewAfter: number
  /** First day whose practice trades count. */
  countedFrom: string
  rules: HourTradeRule[]
}
