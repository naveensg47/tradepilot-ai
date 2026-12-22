import type { HolidayStatus } from './autopilotTypes'

/** What the holiday guard does on a holiday (ADR-0119). AUTO picks per holiday. */
export type HolidayMode = 'AUTO' | 'HALF_SIZE' | 'PAUSE' | 'OFF'

/** One market's next weekend, holidays included. Times are ISO-8601. */
export interface MarketWeekend {
  symbol: string
  /** When the weekend prep starts, while it is on. */
  prepFrom: string
  /** The market's last close before the weekend. */
  closesAt: string
  reopensAt: string
}

/** GET /api/v1/autopilot/quiet-markets. */
export interface QuietMarkets {
  holidayMode: HolidayMode
  /** Get open gold trades ready for the weekend gap (ADR-0120). */
  weekendPrep: boolean
  /** Let the last part of a strong scalp run on as a swing (ADR-0121). */
  scalpToSwing: boolean
  /** The holiday running now, or null. */
  holiday: HolidayStatus | null
  /** The next holidays, soonest first; empty when the guard is off. */
  upcoming: HolidayStatus[]
  weekends: MarketWeekend[]
}

/** GET /api/v1/autopilot/weekend-pause (ADR-0048). */
export interface WeekendPause {
  enabled: boolean
  /** The hours in words, for example "Friday 17:00 to Sunday 18:00 (America/New_York)". */
  window: string
}
