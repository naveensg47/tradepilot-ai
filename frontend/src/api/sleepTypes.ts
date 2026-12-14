/** GET /api/v1/sleep-mode (ADR-0052): sleep mode now and its set-up. */
export interface SleepMode {
  /** True while the safer limits apply. */
  asleep: boolean
  /** When the current sleep ends; fixed, it cannot be made earlier. Null when awake. */
  until: string | null
  scheduleEnabled: boolean
  /** Daily start, local time, "23:30" or "23:30:00". */
  start: string
  /** Daily end, local time; earlier than start means overnight. */
  end: string
  /** Time zone of the schedule, for example "Asia/Kolkata". */
  zone: string
  /** One-off "away until", or null. */
  awayUntil: string | null
  /** Next scheduled start, or null when the schedule is off. */
  nextStart: string | null
  /** What changes while asleep, in plain words. */
  whileAsleep: string[]
}
