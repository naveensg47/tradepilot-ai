/**
 * Shapes returned by /api/v1/autopilot, /api/v1/discipline and /api/v1/calendar/events (Phase 2b,
 * real trades Phase 2c).
 * They mirror the Java records in backend/modules/api/autopilot.
 */

import type { SetupGrade } from '../lib/setupGrade'
import type { Venue } from './venueApi'
import type { StrategyBasis } from './strategyTypes'

/** Discipline state of the account (HLD "Discipline states"). Only ACTIVE opens new trades. */
export type DisciplineState =
  'ACTIVE' | 'COOLDOWN' | 'BLACKOUT' | 'PAUSED' | 'LOCKED_FOR_DAY' | 'KILLED'

/** Today's counters against their limits (DisciplineStatus.Meters). Money is in USD. */
export interface DisciplineMeters {
  equityAtReset: number
  /** Profit or loss realised today; negative for a loss. */
  pnlToday: number
  /** Loss at which the day locks. */
  lossLimit: number
  tradesToday: number
  maxTrades: number
  openPositions: number
  maxOpenPositions: number
  lossStreak: number
  lossStreakLimit: number
  cooldownUntil: string | null
  /** Title of the big news event causing a pause, when there is one. */
  nextEvent: string | null
}

/** Latency watchdog snapshot (ADR-0020). */
export interface LatencyStatus {
  state: 'HEALTHY' | 'PAUSED'
  reason: string | null
  p95Ms: number | null
  lastTickAgeMs: Record<string, number>
  resumesAt: string | null
}

/** One discipline log entry. */
export interface DisciplineEventEntry {
  type: string
  reason: string | null
  detail: string | null
  at: string
}

/** GET /api/v1/autopilot/status. */
export interface AutopilotStatus {
  /** Where allowed trades go: practice (paper) or real orders on the Delta testnet. */
  mode: TradingMode
  state: DisciplineState
  /** Every reason new trades are blocked, in plain words; empty when active. */
  reasons: string[]
  until: string | null
  meters: DisciplineMeters
  latency: LatencyStatus
  killedAt: string | null
  resumeAt: string | null
  nextReset: string
  recentEvents: DisciplineEventEntry[]
  /** Sleep mode (ADR-0052): safer limits apply while asleep. Absent on older servers. */
  sleep?: { asleep: boolean; until: string | null }
  /** Protect a good day (ADR-0072). Absent on older servers. */
  goodDay?: GoodDayStatus
  /** The drawdown brake (ADR-0110); absent on older servers. */
  recovery?: RecoveryStatus
  /** The market holiday running now (ADR-0119); null on a normal day, absent on older servers. */
  holiday?: HolidayStatus | null
  /** Whether the app keeps the Mac awake (ADR-0133); absent on older servers. */
  keepAwake?: KeepAwakeStatus
}

/** Whether the app keeps the Mac awake, and when it last slept (ADR-0133). */
export interface KeepAwakeStatus {
  /** NOT_NEEDED: the autopilot is stopped. NOT_SUPPORTED: the app does not run on a Mac. */
  state: 'ON' | 'NOT_NEEDED' | 'SWITCHED_OFF' | 'NOT_SUPPORTED' | 'FAILED'
  /** The latest sleep since the app started; null when it has not slept. */
  lastSleep: { from: string; to: string; seconds: number } | null
}

/** A market holiday and what the autopilot does on it (ADR-0119). */
export interface HolidayStatus {
  name: string
  /** PAUSE: no new trades. HALF_SIZE: new trades at half size. */
  action: 'PAUSE' | 'HALF_SIZE'
  startsAt: string
  endsAt: string
}

/** The drawdown brake right now (ADR-0110). */
export interface RecoveryStatus {
  /** Whether the brake is on. */
  on: boolean
  /** Fall from the best balance, in percent, that starts Recovery mode; null when off. */
  brakePct: number | null
  /** Whether Recovery mode halves the risk per trade now. */
  recovering: boolean
  /** Best realised balance the fall is measured from; null when off. */
  peak: number | null
  /** Balance now; null when off. */
  balance: number | null
  /** How far the balance is below its best now, in percent; null when off. */
  fallPct: number | null
  /** Balance at which Recovery mode ends; null when not recovering. */
  recoverAt: number | null
  /** The most a new trade risks now, percent of balance. */
  riskPct: number | null
}

/** Protect a good day right now (ADR-0072). */
export interface GoodDayStatus {
  /** Whether the rule is on. */
  on: boolean
  /** Today's gain at which the day is protected, in dollars; null when off. */
  target: number | null
  /** Whether today reached it (holds until midnight). */
  protectedNow: boolean
  /** What protection does. */
  action: 'HALF_SIZE' | 'STOP'
  /** The most a new trade risks now, percent of balance. */
  riskPct: number | null
}

/** A breakout or fake-out at a market open (ADR-0074), with code's suggested plan. */
export interface OpeningBellSetup {
  kind: 'BREAKOUT' | 'FAKEOUT'
  direction: 'LONG' | 'SHORT'
  headline: string
  at: string
  entry: number
  stop: number
  target1: number
  target2: number
}

/** Where a market open stands today. */
export type OpeningBellPhase = 'WAITING' | 'MARKING_RANGE' | 'WATCHING' | 'DONE'

/** One open of one instrument (ADR-0074). */
export interface OpeningBellOpen {
  symbol: string
  session: string
  opensAt: string
  rangeEndsAt: string
  windowEndsAt: string
  phase: OpeningBellPhase
  rangeHigh: number | null
  rangeLow: number | null
  setups: OpeningBellSetup[]
}

/** GET /api/v1/autopilot/opening-bell. */
export interface OpeningBellResponse {
  enabled: boolean
  opens: OpeningBellOpen[]
}

/** POST /api/v1/autopilot/kill. */
export interface KillSummary {
  killedAt: string
  closedPositions: string[]
  cancelledOrders: string[]
  failures: string[]
  resumeInfo: string
}

/** One veto of the pre-trade gate. */
export interface Veto {
  code: string
  message: string
}

/** One row of the decision feed (GET /api/v1/autopilot/checks). */
export interface PreTradeCheck {
  decisionId: number
  symbol: string
  direction: 'LONG' | 'SHORT'
  checklistScore: number | null
  /** True when the autopilot took it. */
  taken: boolean
  state: DisciplineState
  vetoes: Veto[]
  riskPct: string
  checkedAt: string
  /** PAPER: taken as practice. EXCHANGE: sent to Delta as a real (testnet) order. */
  mode: TradingMode
  /** A_PLUS or STANDARD (ADR-0064); the size used is riskPct. Absent on older checks and when grading was off. */
  setupGrade?: SetupGrade | null
  /** The strategy it is based on and why (ADR-0129); absent from older servers and when unknown. */
  strategy?: StrategyBasis | null
}

/** One discipline limit (GET /api/v1/discipline). Numbers are decimal strings. */
export interface DisciplineSettingRow {
  key: string
  label: string
  value: string
  min: string
  max: string
  /** Which direction tightens the rule (and therefore applies at once). */
  stricter: 'HIGHER' | 'LOWER'
  /** A looser value waiting for the next reset. */
  pendingValue: string | null
  pendingAppliesAt: string | null
  /** 0 turns the limit off, so 0 is its loosest value (ADR-0072). Absent on older servers. */
  offAtZero?: boolean
  /** Only whole numbers are allowed (counts and minutes). Absent on older servers. */
  whole?: boolean
  /** The app's own value, to compare the trader's choice with (ADR-0163). Absent on older servers. */
  standard?: string
}

/** GET/PUT /api/v1/discipline. */
export interface DisciplineSettingsResponse {
  settings: DisciplineSettingRow[]
  /** Keys this request made stricter (applied now). */
  tightened: string[]
  nextReset: string
}

/** A scheduled market-moving event (GET /api/v1/calendar/events). */
export interface CalendarEvent {
  id: number
  title: string
  eventTime: string
  impact: 'HIGH' | 'MEDIUM' | 'LOW'
  source: 'MANUAL' | 'FEED'
  /** The kind of news with a known past, matching NewsImpact.kind; null when never measured. */
  kind?: string | null
}

/** How much a kind of news moved prices in the past, against an ordinary day (ADR-0167). */
export type ImpactLevel = 'BIG' | 'SOME' | 'LITTLE'

/** One market after one past release; moves in percent of the price just before it. */
export interface PastRelease {
  time: string
  symbol: string
  /** Furthest distance either way within 15 minutes. */
  max15: number
  /** Furthest distance either way within the first hour. */
  max60: number
  /** Where the price stood after an hour, negative for lower. */
  end60: number
  /** Where the price stood after four hours. */
  end240: number
}

/** What one kind of news usually did to one market; moves in percent. */
export interface MarketImpact {
  symbol: string
  count: number
  first15: number
  hour: number
  normalHour: number
  /** One release in five moved at least this far in the first hour. */
  strongHour: number
  largest: PastRelease
  /** Releases after which the price stood higher an hour later. */
  upAfterHour: number
  level: ImpactLevel
}

/** GET /api/v1/calendar/impact: one kind of US news and everything measured about it. */
export interface NewsImpact {
  kind: string
  label: string
  level: ImpactLevel
  markets: MarketImpact[]
  /** Newest first, one row per market. */
  releases: PastRelease[]
}

/** What a result on one side of the forecast did to one market, 15 minutes later (ADR-0210). */
export interface NewsSide {
  symbol: string
  /** Whether the result came out above or below the forecast. */
  side: 'ABOVE' | 'BELOW'
  /** Where the price usually stood after 15 minutes. */
  usual: 'UP' | 'DOWN' | 'UNCLEAR'
  /** Past releases on this side. */
  releases: number
  /** Of those, how many left the price higher after 15 minutes. */
  up15: number
  /** The middle move after 15 minutes in percent, negative for lower. */
  middle15: number
}

/** GET /api/v1/calendar/outlook: a coming release with what either result usually does. */
export interface NewsOutlook {
  title: string
  time: string
  /** Matches CalendarEvent.kind. */
  kind: string
  forecast: string | null
  previous: string | null
  sides: NewsSide[]
}

/** Where the autopilot sends trades the rules allowed (Phase 2c, ADR-0024). */
export type TradingMode = 'PAPER' | 'EXCHANGE'

/** GET/PUT /api/v1/autopilot/mode. */
export interface TradingModeInfo {
  mode: TradingMode
  /** True when real testnet orders can be switched on now. */
  exchangeAvailable: boolean
  /** Why they cannot, in plain words; null when they can. */
  blocker: string | null
  testnet: boolean
  exchange: string
}

/** Where a real trade stands (TradeStatus in the backend). */
export type TradeStatus =
  | 'PLACING'
  | 'UNCONFIRMED'
  | 'REJECTED'
  | 'WAITING_FOR_ENTRY'
  | 'OPEN'
  | 'CLOSED'
  | 'EXPIRED'
  | 'CANCELLED'

/** What closed a trade. */
export type ExitReason =
  | 'STOP_LOSS'
  | 'TAKE_PROFIT'
  | 'KILL_SWITCH'
  | 'BREAK_EVEN'
  | 'TRAILING_STOP'
  | 'TIME_STOP'
  | 'EARLY_EXIT'
  | 'WEEKEND_CLOSE'
  | 'MADE_WAY'
  | 'MANUAL'
  | 'OTHER'

/** Where the trade manager has an open trade (ADR-0026). */
export type ManagementStage = 'INITIAL' | 'BREAK_EVEN' | 'SECURED' | 'TRAILING' | 'EXITING'

/**
 * Which exits the trade manager follows (ADR-0031): STANDARD for the trading style's own trades;
 * FIXED or FIXED_BREAK_EVEN for an adopted strategy's trade, whose stop and target stay as placed
 * and which closes at its time limit (FIXED_BREAK_EVEN also moves the stop to the entry once, at
 * target1); MULTI_DAY for a multi-day breakout, which only its stop or target ends (ADR-0130);
 * RANGE_TRIAL for the sideways trial, closed after a day at the latest (ADR-0146); NEWS_FIRST_MOVE
 * for a news trade, closed after two hours at the latest (ADR-0168).
 */
export type ExitPlan =
  | 'STANDARD'
  | 'FIXED'
  | 'FIXED_BREAK_EVEN'
  | 'MULTI_DAY'
  | 'RANGE_TRIAL'
  | 'NEWS_FIRST_MOVE'
  | 'GOLD_NIGHT_RETURN'

/** The trade manager's plan for an open trade. Prices are decimal strings. */
export interface TradePlan {
  exitPlan: ExitPlan
  stage: ManagementStage
  /** Stop-loss on Delta now; only ever moves in the trade's favour. */
  stopNow: string
  /** Target 1: part is taken off here and the stop moves to break-even. */
  target1: string
  /** Target 2 (ADR-0041 smarter exits); null for older trades or when there is none. */
  target2?: string | null
  /** When target 2 was reached and the stop was locked in profit; null until then. */
  target2HitAt?: string | null
  openContracts: number
  partialContracts: number
  target1HitAt: string | null
  /** Closed at market then if target 1 has not been reached; null when time stops are off. */
  timeStopAt: string | null
  /** Why the manager is closing it, while it does. */
  exitReason: ExitReason | null
  /** When the last part of a scalp became a swing (ADR-0121); null or absent when it did not. */
  runnerSince?: string | null
  /** That swing's final target; null or absent when it is not one. */
  runnerTarget?: string | null
}

/** One real trade (GET /api/v1/autopilot/trades). Prices and money are decimal strings. */
export interface Trade {
  id: number
  decisionId: number
  symbol: string
  direction: 'LONG' | 'SHORT'
  status: TradeStatus
  contracts: number
  filledContracts: number
  plannedEntry: string
  stopPrice: string
  takeProfitPrice: string
  entryPrice: string | null
  exitPrice: string | null
  fees: string | null
  /** Result after fees in USD, once closed. */
  pnl: string | null
  riskPct: string
  /** Money lost if the stop is hit, before fees. */
  riskAmount: string | null
  exitReason: ExitReason | null
  note: string | null
  createdAt: string
  entryExpiresAt: string
  openedAt: string | null
  closedAt: string | null
  /** The trade manager's plan, once the entry has filled. */
  plan: TradePlan | null
  /** A_PLUS or STANDARD (ADR-0064); the size used is riskPct. Absent on older trades and when grading was off. */
  setupGrade?: SetupGrade | null
  /** Delta account the order went to (ADR-0109); absent from older servers, which means TESTNET. */
  venue?: Venue
  /**
   * Scalp, intraday or swing (ADR-0114): the AI picks it per trade. Absent from older servers and
   * when it cannot be told.
   */
  tradeType?: TradeType | null
  /** True when the type was worked out from the candle size of a trade made before types. */
  tradeTypeInferred?: boolean
  /** The chart the type is read on, for example "1h". */
  tradeTypeChart?: string | null
  /** TP1, TP2 and TP3 as planned (moved with the entry); absent when unknown. */
  target1?: string | null
  target2?: string | null
  target3?: string | null
  /** The strategy it is based on and why (ADR-0129); absent from older servers and when unknown. */
  strategy?: StrategyBasis | null
}

/** The kind of trade (ADR-0114): a quick scalp, an intraday trade or a swing. */
export type TradeType = 'SCALP' | 'INTRADAY' | 'SWING'

/** POST /api/v1/autopilot/trades/{id}/close. */
export interface CloseTradeResult {
  message: string
}

/** One step of a trade's audit log. */
export interface TradeStep {
  type: string
  detail: string
  at: string
}

/** GET /api/v1/autopilot/trades/{id}. */
export interface TradeDetail {
  trade: Trade
  events: TradeStep[]
}

/** A position as Delta shows it. */
export interface ExchangePosition {
  symbol: string
  side: 'LONG' | 'SHORT'
  contracts: number
  entryPrice: string | null
}

/** An open order as Delta shows it, including the waiting stop-loss and take-profit legs. */
export interface ExchangeOrderRow {
  id: number
  symbol: string
  side: 'BUY' | 'SELL'
  kind: 'ENTRY' | 'STOP_LOSS' | 'TAKE_PROFIT' | 'OTHER'
  contracts: number
  price: string | null
  state: string
  /** True when TradePilot placed it. */
  fromApp: boolean
}

/** GET /api/v1/autopilot/exchange: read live from Delta. */
export interface ExchangeAccount {
  fetchedAt: string
  testnet: boolean
  asset: string
  balance: string | null
  positions: ExchangePosition[]
  orders: ExchangeOrderRow[]
  /** Why Delta could not be read, in plain words; null when it could. */
  error: string | null
}

/** Decisions of one instrument that ended one way. */
export interface OutcomeCount {
  symbol: string
  /** SIGNAL or a skip reason code. */
  result: string
  count: number
  /** Average AI answer time of these decisions, or null without AI. */
  avgAiLatencyMs: number | null
}

/** GET /api/v1/autopilot/why-no-trades: why the autopilot stayed quiet (ADR-0029). */
export interface WhyNoTrades {
  since: string
  hours: number
  outcomes: OutcomeCount[]
  /** ALLOWED or a veto code, with how often. */
  checks: Record<string, number>
  tradingMode: 'PAPER' | 'EXCHANGE'
  exchangeBlocker: string | null
  styles: Record<string, string>
  aiSpentToday: number
  aiDollarsPerDay: number
}
