/** Kinds of history file Delta exports (ADR-0160). */
export type HistoryFileKind = 'FILLS' | 'ORDERS' | 'ASSETS'

/** Habits that are checked. */
export type HabitKey =
  | 'FEES'
  | 'BIG_LOSSES'
  | 'LIQUIDATED'
  | 'NO_STOP'
  | 'QUICK_RETURN'
  | 'BIGGER_AFTER_LOSS'
  | 'ADDED_WHILE_LOSING'
  | 'AFTER_LOSSES'
  | 'MANY_TRADES'

/** Ways the trades are split. */
export type OwnTradesSplit = 'MARKET' | 'SIDE' | 'HOUR' | 'WEEKDAY' | 'HELD' | 'SIZE'

/** The main numbers, in dollars; averages and medians are null when nothing is known. */
export interface OwnTradesTotals {
  trades: number
  wins: number
  gross: number
  fees: number
  funding: number
  net: number
  averageWin: number | null
  averageLoss: number | null
  tradingDays: number
  mostTradesInADay: number
  typicalMinutesWon: number | null
  typicalMinutesLost: number | null
  /** Position value divided by the balance. */
  typicalTimesBalance: number | null
  /** Percent of the balance one trade paid in fees. */
  typicalFeePct: number | null
  /** Percent of the balance one losing trade took. */
  typicalLossPct: number | null
  deposited: number | null
  withdrawn: number | null
}

/** One checked habit. */
export interface Habit {
  key: HabitKey
  finding: 'COSTLY' | 'FINE' | 'TOO_FEW' | 'NOT_CHECKED'
  trades: number
  /** Dollars; zero unless costly. */
  cost: number
  average: number | null
  /** Average of the other trades; for BIG_LOSSES the average win. */
  averageOthers: number | null
  couldBeChance: boolean
}

/** One row of a split. */
export interface OwnTradesGroup {
  key: string
  trades: number
  wins: number
  net: number
  average: number
}

/** One finished trade. */
export interface OwnTradeLine {
  contract: string
  side: 'LONG' | 'SHORT'
  openedAt: string
  closedAt: string
  entryPrice: number
  exitPrice: number
  largestValue: number
  timesBalance: number | null
  fees: number
  net: number
  habits: HabitKey[]
}

/** What the trader's own trades show. */
export interface OwnTradesReport {
  files: HistoryFileKind[]
  from: string
  to: string
  totals: OwnTradesTotals
  /** Costliest first. */
  habits: Habit[]
  splits: Record<OwnTradesSplit, OwnTradesGroup[]>
  /** Newest first. */
  trades: OwnTradeLine[]
  stillOpen: string[]
  skipped: string[]
  /** Dollars the rebuilt results differ from Asset History; null when not comparable. */
  accountDifference: number | null
}

/** The app's rules, in the order the replay switches them on (ADR-0161). */
export type ReplayRule =
  'SIZE' | 'TRADES_PER_DAY' | 'DAILY_LOSS' | 'LOSS_BREAK' | 'OPEN_TRADES' | 'PROTECTION'

/** One result, in dollars. */
export interface ReplayOutcome {
  trades: number
  wins: number
  fees: number
  net: number
  /** Largest single loss, negative; zero without a loss. */
  worstTrade: number
}

/** The trader's own trades with the app's limits kept. */
export interface RulesReplay {
  /** The trader's settings that were used. */
  limits: {
    riskPct: number
    maxLeverage: number
    maxTradesPerDay: number
    dailyLossPct: number
    lossStreak: number
    cooldownMinutes: number
    maxOpenPositions: number
  }
  /** Balance at the first trade plus later deposits. */
  moneyIn: number
  actual: ReplayOutcome
  withRules: ReplayOutcome
  /** Each result includes the rules before it. */
  steps: { rule: ReplayRule; trades: number; net: number }[]
  /** Trades sized by their own stop. */
  ownStop: number
}
