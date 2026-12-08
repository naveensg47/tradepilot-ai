/**
 * Shapes returned by /api/v1/autopilot, /api/v1/discipline and /api/v1/calendar/events (Phase 2b).
 * They mirror the Java records in backend/modules/api/autopilot.
 */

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
  /** PAPER in Phase 2b: signals are checked, nothing is sent to the exchange yet. */
  mode: 'PAPER' | 'SIGNALS_ONLY' | 'AUTOPILOT'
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
  /** True when the autopilot took it (a paper trade in Phase 2b). */
  taken: boolean
  state: DisciplineState
  vetoes: Veto[]
  riskPct: string
  checkedAt: string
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
}
