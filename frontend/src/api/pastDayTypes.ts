import type { TradeType } from './autopilotTypes'

/** A market whose past days can be traded again (ADR-0200). Days are ISO dates, newest first. */
export interface PastDayMarket {
  key: string
  name: string
  account: 'DELTA' | 'ZERODHA'
  days: string[]
}

/** One of the hardest days of a market (ADR-0204). Percentages compare with the day before. */
export interface HardDay {
  day: string
  movePct: number
  rangePct: number
  story: string | null
}

/** The hardest days first, and what the account puts at risk; null when trades have a fixed size. */
export interface HardDays {
  days: HardDay[]
  stakes: { riskPct: number; dailyLossPct: number } | null
}

/** One 5 minute candle. */
export interface PastDayCandle {
  start: string
  open: number
  high: number
  low: number
  close: number
}

/** Why a replayed trade ended; OPEN while it still runs today. */
export type PastDayEnd = 'TARGET' | 'STOP' | 'BREAK_EVEN' | 'TIME' | 'EXPIRY' | 'HAND' | 'OPEN'

/** One trade of a replayed day. */
export interface PastDayTrade {
  type: TradeType
  strategy: string
  side: 'BUY' | 'SELL'
  reason: string
  openedAt: string
  entry: number
  stop: number | null
  target: number | null
  closedAt: string | null
  exit: number | null
  ended: PastDayEnd
  money: number
  risk: number
}

/** A trade that was wanted but not taken. */
export interface PastDayMissed {
  at: string
  what: string
  why: string
}

/** What became of the day for the strategies or for the AI. */
export interface PastDayResult {
  trades: PastDayTrade[]
  missed: PastDayMissed[]
  notes: string[]
}

/** A past day with the trades of the strategies. */
export interface PastDay {
  market: PastDayMarket
  chart: {
    zone: string
    currency: 'USD' | 'INR'
    opens: string
    closes: string
    candles: PastDayCandle[]
  }
  rules: PastDayResult
}

/** One way to ask the AI, with its cost. */
export interface PastDayChoice {
  everyMinutes: number
  questions: number
  expectedUsd: number
  mostUsd: number
}

/** Where the AI's run of a day stands. */
export interface PastDayRun {
  status: 'WAITING' | 'ASKED' | 'DONE' | 'STOPPED' | 'FAILED'
  everyMinutes: number
  questions: number
  expectedUsd: number
  costUsd: number | null
  sentAt: string | null
  note: string | null
}

/** What the AI said at one moment. */
export interface PastDayRead {
  at: string
  action: 'BUY' | 'SELL' | 'WAIT' | 'NONE' | 'FAILED'
  words: string | null
  waiting: { side: 'BUY' | 'SELL'; price: number }[]
}

/** The AI's part of a day: what it would cost, or what it did. */
export interface PastDayAi {
  unavailable: string | null
  model: string
  choices: PastDayChoice[]
  freeTodayUsd: number
  run: PastDayRun | null
  reads: PastDayRead[]
  result: PastDayResult | null
}

/** A trade the user places on a hidden day (ADR-0203). Times are the day's own. */
export interface PastDayOrder {
  at: string
  type: TradeType
  side: 'BUY' | 'SELL'
  stop: number
  target: number
  closeAt: string | null
}

/** One trader's result of a whole day. */
export interface PastDayGameScore {
  money: number
  trades: number
  won: number
}

/** A finished hidden day; the AI's result is null while it has not traded it. */
export interface PastDayGame {
  market: string
  day: string
  currency: 'USD' | 'INR'
  own: PastDayGameScore
  rules: PastDayGameScore
  ai: PastDayGameScore | null
}

/** A practice round (ADR-0205); stars and money are null until it is finished. */
export interface PracticeRound {
  on: string
  market: string
  day: string
  stars: number | null
  money: number | null
  currency: 'USD' | 'INR' | null
}

/** Where the practice stands; rounds are newest first. */
export interface Practice {
  today: string
  streak: number
  best: number
  rounds: PracticeRound[]
}
