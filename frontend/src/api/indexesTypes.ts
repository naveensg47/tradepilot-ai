import type { TradeType } from './autopilotTypes'

/** What one Indian index waits for (ADR-0195). Prices are plain numbers; days are ISO dates. */
export interface IndexMarket {
  key: string
  name: string
  /** Units in one futures lot. */
  lotSize: number
  /** Newest price; null before the first read. */
  last: number | null
  /** Trading day of that price. */
  lastDay: string | null
  /** When prices were last read. */
  checkedAt: string | null
  /** A daily close above this makes a buy. */
  buyAbove: number | null
  /** A daily close below this makes a sell. */
  sellBelow: number | null
  /** What the newest check found. */
  note: string
}

/** WAITING for the next open, RUNNING, or ended at its TARGET or STOPPED. */
export type IndexSuggestionState = 'WAITING' | 'RUNNING' | 'TARGET' | 'STOPPED'

/** One suggested trade, followed on paper. Prices are null until it starts or ends. */
export interface IndexSuggestion {
  id: number
  market: string
  signalDay: string
  side: 'BUY' | 'SELL'
  state: IndexSuggestionState
  stopPoints: number
  targetPoints: number
  lotSize: number
  entryDay: string | null
  entry: number | null
  stop: number | null
  target: number | null
  exitDay: string | null
  exit: number | null
  /** Points won or lost after costs; null until it ends. */
  netPoints: number | null
}

/** Everything the Nifty and Sensex page shows. */
export interface Indexes {
  enabled: boolean
  markets: IndexMarket[]
  /** Newest first. */
  suggestions: IndexSuggestion[]
}

/** One candle. `time` is the Unix second it starts. The free feed gives no volume for an index. */
export interface IndexCandle {
  time: number
  open: number
  high: number
  low: number
  close: number
}

/** Candle sizes the price feed has for the indexes. */
export type IndexInterval = '1m' | '5m' | '15m' | '1h' | '1d'

/** Candles of one index, oldest first (ADR-0199). */
export interface IndexCandles {
  market: string
  interval: IndexInterval
  /** Time of the newest price. */
  at: string | null
  candles: IndexCandle[]
}

/** Where one index stands today. Everything unknown is null. */
export interface IndexState {
  market: string
  name: string
  /** Whether the exchange trades now. */
  open: boolean
  /** When it next opens. */
  nextOpen: string | null
  last: number | null
  /** Time of that price. */
  at: string | null
  /** Since the previous day's close. */
  changePoints: number | null
  changePct: number | null
  dayOpen: number | null
  dayHigh: number | null
  dayLow: number | null
  /** Highest and lowest price of the first 15 minutes. */
  openingHigh: number | null
  openingLow: number | null
  previousHigh: number | null
  previousLow: number | null
  previousClose: number | null
  /** Average close of 50 days. */
  average50: number | null
  /** India VIX: the yearly move in percent that option prices expect. */
  vix: number | null
  vixAt: string | null
}

/** One strike of the option chain. Prices per unit; day loss in rupees per lot. */
export interface IndexStrike {
  strike: number
  call: number | null
  put: number | null
  callDayLoss: number | null
  putDayLoss: number | null
}

/** Options near the price for the next expiry. */
export interface IndexOptionChain {
  market: string
  /** Index price the chain was worked out at. */
  spot: number | null
  at: string | null
  /** Expiry day (ISO date). */
  expiry: string | null
  vix: number | null
  lotSize: number
  /** True while prices are worked out from VIX instead of read from Kite. */
  estimated: boolean
  strikes: IndexStrike[]
}

/** What a paper trade buys or sells: a future, or a call (CE) or put (PE). */
export interface IndexLeg {
  side: 'BUY' | 'SELL'
  kind: 'FUT' | 'CE' | 'PE'
  strike: number | null
  expiry: string | null
  units: number
  entry: number | null
  last: number | null
  exit: number | null
}

/** Why a paper trade ended. */
export type IndexExitReason = 'TARGET' | 'STOP' | 'TIME' | 'EXPIRY'

/** One paper trade. `side` is the view on the index; money is rupees. */
export interface IndexTrade {
  /** "P12" for an option trade, "F7" for a daily futures suggestion. */
  id: string
  market: string
  type: TradeType
  strategy: string
  reason: string
  state: 'WAITING' | 'OPEN' | 'CLOSED'
  side: 'BUY' | 'SELL'
  entryIndex: number | null
  stopIndex: number | null
  targetIndex: number | null
  exitIndex: number | null
  legs: IndexLeg[]
  lots: number
  openedAt: string | null
  closedAt: string | null
  exitReason: IndexExitReason | null
  grossRupees: number | null
  chargesRupees: number | null
  /** After charges; of an open trade, if it ended now. A running future has none until it ends. */
  netRupees: number | null
  /** Of a future the loss at its stop, which a jump in price can exceed. */
  maxLossRupees: number | null
  /** True when an option price in it is worked out, not read from Kite. */
  estimated: boolean
}

/** Ended paper trades added up. */
export interface IndexTally {
  trades: number
  won: number
  netRupees: number
  chargesRupees: number
}

/** One rule: its trade type and what it has made. A type can have several rules. */
export interface IndexTypeSummary {
  type: TradeType
  /** Null when no rule is in use. */
  strategy: string | null
  /** What the test on past prices said, in one plain line. */
  pastTest: string
  on: boolean
  /** Trades running or waiting. The two tallies count ended ones only. */
  open: number
  today: IndexTally
  total: IndexTally
}

/** Results per rule, and per day for the last 30 days. */
export interface IndexSummary {
  types: IndexTypeSummary[]
  days: { day: string; trades: number; won: number; netRupees: number }[]
}

/** A sector's or share's move since the previous close. */
export interface IndexMove {
  name: string
  last: number
  changePct: number
  at: string
}

/** What carries the indexes today (ADR-0199). */
export interface IndexBreadth {
  at: string | null
  sectors: IndexMove[]
  shares: IndexMove[]
}
