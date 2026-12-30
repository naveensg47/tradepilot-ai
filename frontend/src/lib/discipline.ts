import type {
  DisciplineSettingRow,
  DisciplineState,
  GoodDayStatus,
  RecoveryStatus,
} from '../api/autopilotTypes'

/**
 * Plain words for each discipline state (HLD "Discipline states"): a short title a trader reads
 * at a glance, and a colour tone. The reasons from the backend say exactly why.
 */
export const STATE_LABELS: Readonly<Record<DisciplineState, string>> = {
  ACTIVE: 'Ready to trade',
  COOLDOWN: 'Taking a break',
  BLACKOUT: 'Paused for big news',
  PAUSED: 'Paused',
  LOCKED_FOR_DAY: 'Done for today',
  KILLED: 'Stopped by you',
}

/** Colour tone of a state: green when trading is allowed, amber for short pauses, red when stopped. */
export type StateTone = 'ok' | 'wait' | 'stop'

/**
 * Tone of a state.
 *
 * @param state discipline state
 */
export function stateTone(state: DisciplineState): StateTone {
  switch (state) {
    case 'ACTIVE':
      return 'ok'
    case 'COOLDOWN':
    case 'BLACKOUT':
    case 'PAUSED':
      return 'wait'
    default:
      return 'stop'
  }
}

/** Tailwind classes for each tone (badge background and text). */
export const TONE_CLASS: Readonly<Record<StateTone, string>> = {
  ok: 'bg-emerald-500/15 text-emerald-300 border-emerald-500/40',
  wait: 'bg-amber-500/15 text-amber-200 border-amber-500/40',
  stop: 'bg-rose-500/15 text-rose-200 border-rose-500/40',
}

/**
 * Share of a limit used, 0 to 1, for a meter bar.
 *
 * @param used amount used
 * @param limit the limit
 */
export function meterFraction(used: number, limit: number): number {
  if (!(limit > 0) || !(used > 0)) {
    return 0
  }
  return Math.min(1, used / limit)
}

/**
 * Today's loss as a positive number (0 on a winning day), for the loss meter.
 *
 * @param pnlToday profit or loss realised today
 */
export function lossToday(pnlToday: number): number {
  return pnlToday < 0 ? -pnlToday : 0
}

/**
 * Formats a time as a local clock time, with "tomorrow" when it is on the next day, for example
 * "00:00 tomorrow".
 *
 * @param iso ISO-8601 time, or null
 * @param nowMillis current time, injectable for tests
 */
export function formatClock(iso: string | null, nowMillis = Date.now()): string {
  if (!iso) {
    return '—'
  }
  const at = new Date(iso)
  const now = new Date(nowMillis)
  const time = at.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false })
  const sameDay = at.toDateString() === now.toDateString()
  if (sameDay) {
    return time
  }
  const tomorrow = new Date(nowMillis)
  tomorrow.setDate(tomorrow.getDate() + 1)
  if (at.toDateString() === tomorrow.toDateString()) {
    return `${time} tomorrow`
  }
  return `${at.toLocaleDateString()} ${time}`
}

/** What a change to a limit will do. */
export type ChangeEffect = 'none' | 'now' | 'at-reset' | 'invalid'

/**
 * Tells whether a requested value applies now (stricter), waits for the reset (looser), changes
 * nothing, or is out of range. Mirrors DisciplineSetting.isTightening in the backend, so the
 * form can say what will happen before the user saves.
 *
 * @param row the limit as the server sent it
 * @param input the value typed by the user
 */
export function changeEffect(row: DisciplineSettingRow, input: string): ChangeEffect {
  const value = Number(input)
  if (input.trim() === '' || !Number.isFinite(value)) {
    return 'invalid'
  }
  if (value < Number(row.min) || value > Number(row.max)) {
    return 'invalid'
  }
  if (row.whole && !Number.isInteger(value)) {
    return 'invalid'
  }
  const current = Number(row.value)
  if (value === current) {
    return 'none'
  }
  if (row.offAtZero && (value === 0 || current === 0)) {
    // 0 turns the rule off: switching it on is stricter, switching it off is looser (ADR-0072).
    return current === 0 ? 'now' : 'at-reset'
  }
  const stricter = row.stricter === 'HIGHER' ? value > current : value < current
  return stricter ? 'now' : 'at-reset'
}

/** A limit this many times looser than the standard is called "much looser". */
const MUCH_LOOSER = 2

/**
 * How much looser than the app's standard a limit is (ADR-0163): "much" beyond twice the standard,
 * "a-little" up to that, null when it is as strict, stricter or not comparable. A rule switched off
 * is always much looser. It only describes a choice; every value in the range stays allowed.
 *
 * @param row the limit as the server sent it
 * @param value the value to judge, the one in force by default
 */
export function looseness(
  row: DisciplineSettingRow,
  value: string = row.value,
): 'much' | 'a-little' | null {
  const standard = Number(row.standard)
  const chosen = Number(value)
  if (!(standard > 0) || value.trim() === '' || !Number.isFinite(chosen)) {
    return null
  }
  if (chosen <= 0) {
    // 0 is the loosest value where higher is stricter and where 0 switches the rule off.
    return row.offAtZero || row.stricter === 'HIGHER' ? 'much' : null
  }
  const times = row.stricter === 'HIGHER' ? standard / chosen : chosen / standard
  return times > MUCH_LOOSER ? 'much' : times > 1 ? 'a-little' : null
}

/**
 * The limits in force that are much looser than the standard.
 *
 * @param rows the limits as the server sent them, or undefined while loading
 */
export function looseLimits(
  rows: readonly DisciplineSettingRow[] | undefined,
): DisciplineSettingRow[] {
  return (rows ?? []).filter((r) => looseness(r) === 'much')
}

/**
 * "4 limits are much looser than standard", or null when there are none.
 *
 * @param count how many
 */
export function looseLimitsTitle(count: number): string | null {
  if (count === 0) {
    return null
  }
  return count === 1
    ? '1 limit is much looser than standard'
    : `${count} limits are much looser than standard`
}

/** What saving one row of the limits form will do, given the waiting change if any. */
export type RowChange = ChangeEffect | 'withdraw'

/**
 * The value the user has asked for: the waiting looser value when there is one, otherwise the
 * value in force. The form starts from it, so saving another limit never touches a waiting change
 * (R04: unrelated edits preserve pending settings).
 *
 * @param row the limit as the server sent it
 */
export function configuredValue(row: DisciplineSettingRow): string {
  return row.pendingValue ?? row.value
}

/**
 * What saving this row will do. Unchanged from the configured value: nothing, so it is not sent.
 * Set back to the value in force while a change waits: the waiting change is withdrawn. Otherwise
 * stricter applies now and looser waits for the reset, as {@link changeEffect} says.
 *
 * @param row the limit as the server sent it
 * @param input the value typed by the user
 */
export function rowChange(row: DisciplineSettingRow, input: string): RowChange {
  const effect = changeEffect(row, input)
  if (effect === 'invalid') {
    return effect
  }
  if (Number(input) === Number(configuredValue(row))) {
    return 'none'
  }
  if (row.pendingValue != null && effect === 'none') {
    return 'withdraw'
  }
  return effect
}

/**
 * A fingerprint of the limits as the server last sent them: the value in force and any waiting
 * change for every limit. When it changes while the form is open, the limits were changed somewhere
 * else (another screen, or a waiting change took effect at midnight) (U10).
 *
 * @param rows the limits as the server sent them
 */
export function settingsVersion(rows: readonly DisciplineSettingRow[]): string {
  return rows
    .map((r) => `${r.key}=${r.value}/${r.pendingValue ?? ''}@${r.pendingAppliesAt ?? ''}`)
    .join(',')
}

/**
 * The form's starting inputs: every limit at the value the user has asked for (see
 * {@link configuredValue}).
 *
 * @param rows the limits as the server sent them
 */
export function configuredValues(rows: readonly DisciplineSettingRow[]): Record<string, string> {
  return Object.fromEntries(rows.map((r) => [r.key, configuredValue(r)]))
}

/**
 * Whether the user has typed anything different from the values the form started from. Numbers
 * are compared as numbers, so "3" and "3.0" are the same.
 *
 * @param inputs what the form holds now
 * @param start what it started from
 */
export function hasEdits(
  inputs: Readonly<Record<string, string>>,
  start: Readonly<Record<string, string>>,
): boolean {
  return Object.keys(editedValues(inputs, start)).length > 0
}

/** Keep local edits only. Untouched limits must follow the latest server values. */
export function editedValues(
  inputs: Readonly<Record<string, string>>,
  start: Readonly<Record<string, string>>,
): Record<string, string> {
  return Object.fromEntries(
    Object.entries(inputs).filter(([key, typed]) => {
      const original = start[key]
      return original !== undefined && (typed.trim() === '' || Number(typed) !== Number(original))
    }),
  )
}

/** Friendly names for discipline log entries (DisciplineEventType in the backend). */
export const EVENT_LABELS: Readonly<Record<string, string>> = {
  STATE_CHANGED: 'Status changed',
  KILL: 'Kill switch pressed',
  RESUME_REQUESTED: 'Asked to resume',
  RESUMED: 'Resumed',
  SETTING_TIGHTENED: 'Limit made stricter',
  SETTING_PENDING: 'Looser limit waiting for midnight',
  SETTING_APPLIED: 'Looser limit now in force',
  SETTING_CANCELLED: 'Waiting change withdrawn',
  GOOD_DAY_PROTECTED: 'Good day protected',
  RECOVERY_MODE_ON: 'Recovery mode on: half size',
  RECOVERY_MODE_OFF: 'Recovery mode off: full size',
}

/**
 * One plain line on "protect a good day" (ADR-0072) for the Autopilot page, or null when the rule
 * is off or the server is older. It never promises a profit: it says what happens after a gain.
 *
 * @param g the status's good-day view
 * @param formatUsd money formatter
 */
export function goodDayLine(
  g: GoodDayStatus | undefined,
  formatUsd: (value: number) => string,
): { text: string; protectedNow: boolean } | null {
  if (!g || !g.on || g.target == null) {
    return null
  }
  const target = formatUsd(g.target)
  if (g.protectedNow) {
    return g.action === 'STOP'
      ? {
          text: `Good day protected: up ${target}+ today, no new trades until midnight.`,
          protectedNow: true,
        }
      : {
          text: `Good day protected: up ${target}+ today, so trades use a smaller size (up to ${g.riskPct ?? '?'}% risk each) until midnight.`,
          protectedNow: true,
        }
  }
  return {
    text:
      g.action === 'STOP'
        ? `Once today is up ${target}, the autopilot stops for the day.`
        : `Once today is up ${target}, the rest of the day trades at half size.`,
    protectedNow: false,
  }
}

/**
 * One plain line on the drawdown brake (ADR-0110), or null when it is off or the server is older.
 * In Recovery mode it says what changed and when it ends; otherwise how far the balance is from its
 * best. It never promises a recovery.
 *
 * @param r the status's recovery view
 * @param formatUsd money formatter
 */
export function recoveryLine(
  r: RecoveryStatus | undefined,
  formatUsd: (value: number) => string,
): { text: string; recovering: boolean } | null {
  if (!r || !r.on || r.brakePct == null) {
    return null
  }
  if (r.recovering && r.recoverAt != null && r.peak != null) {
    return {
      text: `Recovery mode: the balance is ${r.fallPct ?? '?'}% below its best (${formatUsd(r.peak)}), so trades use a smaller size (up to ${r.riskPct ?? '?'}% risk each) until it is back to ${formatUsd(r.recoverAt)}.`,
      recovering: true,
    }
  }
  const from = r.fallPct && r.fallPct > 0 ? `${r.fallPct}% below its best now. ` : ''
  return {
    text: `${from}If the balance falls ${r.brakePct}% below its best, trades go to half size until half is won back.`,
    recovering: false,
  }
}
