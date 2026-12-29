import type { AutopilotStatus, CalendarEvent } from '../api/autopilotTypes'
import type { MarketClosure } from '../api/insightsTypes'
import { assetName, formatUsd } from './decisions'
import { recoveryLine, STATE_LABELS, stateTone, type StateTone } from './discipline'
import { holidayLine } from './quietMarkets'

/**
 * The words of Home's "Right now" panel and of the state in the top bar (ADR-0162): what the
 * autopilot is doing, what happens next and what needs a look. Pure functions, so every sentence
 * can be tested without a page.
 */

/** Which markets are closed now, judged against all markets the app follows. */
export interface MarketHours {
  /** True when no market is open, so the autopilot cannot look for trades at all. */
  allClosed: boolean
  /** The markets that are open, in the order given. */
  open: string[]
  /** The closures, as the server sent them. */
  closures: readonly MarketClosure[]
  /** The first reopening, or null when none is known. */
  reopensAt: string | null
}

/** Colours of the panel: those of the autopilot's state, plus a quiet one for closed markets. */
export type NowTone = StateTone | 'closed'

/** Events further away than this are not "next" yet. */
const NEWS_AHEAD_MS = 12 * 3_600_000
/** A weekday alone is clear up to this many days ahead; after that the date is added. */
const WEEKDAY_CLEAR_MS = 6 * 86_400_000

/**
 * Compares the closed markets with all followed ones.
 *
 * @param closures the markets closed now
 * @param symbols every followed market
 */
export function marketHours(
  closures: readonly MarketClosure[],
  symbols: readonly string[],
): MarketHours {
  const closed = new Set(closures.map((c) => c.symbol))
  const open = symbols.filter((s) => !closed.has(s))
  const times = closures
    .map((c) => c.reopensAt)
    .filter((t): t is string => t != null && Number.isFinite(Date.parse(t)))
    .sort((a, b) => Date.parse(a) - Date.parse(b))
  return {
    allClosed: closures.length > 0 && open.length === 0,
    open,
    closures,
    reopensAt: times[0] ?? null,
  }
}

/**
 * A coming time as short as it can be while still clear, in the viewer's time zone: "14:30" today,
 * "Mon 04:30" this week, "Mon 4 Jan 04:30" later.
 *
 * @param iso ISO-8601 time
 * @param now current time in milliseconds
 */
export function soonText(iso: string, now: number): string {
  const at = new Date(iso)
  const time = at.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })
  if (at.toDateString() === new Date(now).toDateString()) {
    return time
  }
  const weekday = at.toLocaleDateString('en-GB', { weekday: 'short' })
  if (at.getTime() - now < WEEKDAY_CLEAR_MS) {
    return `${weekday} ${time}`
  }
  return `${weekday} ${at.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })} ${time}`
}

/**
 * The state for the top bar: the autopilot's own state, except that "Ready to trade" becomes
 * "Closed until Mon 04:30" while every market is closed.
 *
 * @param status the autopilot's status
 * @param hours which markets are closed
 * @param now current time in milliseconds
 */
export function stateBadge(
  status: Pick<AutopilotStatus, 'state'>,
  hours: MarketHours,
  now: number,
): { label: string; tone: NowTone } {
  if (status.state === 'ACTIVE' && hours.allClosed) {
    return {
      label: hours.reopensAt ? `Closed until ${soonText(hours.reopensAt, now)}` : 'Markets closed',
      tone: 'closed',
    }
  }
  return { label: STATE_LABELS[status.state], tone: stateTone(status.state) }
}

/** The panel's big line, the sentence under it and its colour. */
export interface Headline {
  title: string
  text: string
  tone: NowTone
}

/**
 * The one answer on top of Home. A stop by hand wins over everything, then closed markets, then any
 * other pause; only then is it "running" or "watching".
 *
 * @param status the autopilot's status, or null when it could not be read just now
 * @param hours which markets are closed
 * @param trades open positions and orders waiting for their price; null when that is not known
 * @param now current time in milliseconds
 */
export function headline(
  status: AutopilotStatus | null,
  hours: MarketHours,
  trades: { open: number; waiting: number } | null,
  now: number,
): Headline {
  const running = trades?.open ?? 0
  if (!status) {
    return {
      title: 'Autopilot status not confirmed',
      text: 'Its state could not be read just now. Check your positions on Delta if in doubt.',
      tone: 'wait',
    }
  }
  if (hours.allClosed && status.state !== 'KILLED') {
    const holiday = hours.closures[0].holiday
    const after = hours.reopensAt
      ? `The autopilot starts again ${soonText(hours.reopensAt, now)}.`
      : 'The autopilot starts again when they open.'
    return {
      title: `Closed for ${holiday ?? 'the weekend'}`,
      text: running > 0 ? `${after} Open trades are still looked after.` : after,
      tone: 'closed',
    }
  }
  if (status.state !== 'ACTIVE') {
    return {
      title: STATE_LABELS[status.state],
      text: status.reasons[0] ?? 'No new trades for now.',
      tone: stateTone(status.state),
    }
  }
  const markets = joined(hours.open.map(assetName))
  const m = status.meters
  const parts = [
    status.mode === 'PAPER' ? 'Practice only: no orders go to Delta.' : 'Orders go to Delta.',
  ]
  if (m.openPositions >= m.maxOpenPositions) {
    parts.push(`No room for another trade until one closes (limit ${m.maxOpenPositions}).`)
  } else if (running > 0) {
    parts.push(`Watching ${markets || 'the markets'} for more.`)
  }
  for (const c of hours.closures) {
    parts.push(
      `${assetName(c.symbol)} is closed${c.reopensAt ? ` until ${soonText(c.reopensAt, now)}` : ''}.`,
    )
  }
  return { title: activeTitle(trades, markets || 'the markets'), text: parts.join(' '), tone: 'ok' }
}

/** The big line while the autopilot may trade. It never says "watching" when trades are unknown. */
function activeTitle(trades: { open: number; waiting: number } | null, markets: string): string {
  if (!trades) {
    return STATE_LABELS.ACTIVE
  }
  if (trades.open > 0) {
    return `${trades.open} trade${trades.open === 1 ? '' : 's'} running`
  }
  if (trades.waiting > 0) {
    return `${trades.waiting} order${trades.waiting === 1 ? '' : 's'} waiting for the entry price`
  }
  return `Watching ${markets} for a trade`
}

/**
 * The next big news event of the coming hours, around which no new trades are opened.
 *
 * @param events the calendar's coming events
 * @param now current time in milliseconds
 * @returns for example "US jobless claims at 19:20", or null
 */
export function nextNews(events: readonly CalendarEvent[], now: number): string | null {
  const next = events
    .filter((e) => {
      const ahead = Date.parse(e.eventTime) - now
      return e.impact === 'HIGH' && ahead > 0 && ahead <= NEWS_AHEAD_MS
    })
    .sort((a, b) => Date.parse(a.eventTime) - Date.parse(b.eventTime))[0]
  return next ? `${next.title} at ${soonText(next.eventTime, now)}` : null
}

/**
 * What the status says needs a look, beyond what the headline already tells: a pause hidden behind
 * closed markets, smaller trades on a holiday and Recovery mode.
 *
 * @param status the autopilot's status
 * @param hours which markets are closed
 */
export function statusAlerts(
  status: AutopilotStatus,
  hours: MarketHours,
): { title: string; text: string; to: string }[] {
  const alerts: { title: string; text: string; to: string }[] = []
  if (hours.allClosed && status.state !== 'ACTIVE' && status.state !== 'KILLED') {
    alerts.push({
      title: STATE_LABELS[status.state],
      text: status.reasons[0] ?? 'No new trades for now.',
      to: '/autopilot',
    })
  }
  if (status.holiday?.action === 'HALF_SIZE') {
    alerts.push({
      title: 'Holiday: half size',
      text: holidayLine(status.holiday) ?? '',
      to: '/settings/quiet-markets',
    })
  }
  const recovery = recoveryLine(status.recovery, formatUsd)
  if (recovery?.recovering) {
    alerts.push({
      title: 'Recovery mode: half size',
      text: recovery.text.replace(/^Recovery mode: the/, 'The'),
      to: '/autopilot',
    })
  }
  return alerts
}

/** "a", "a and b", "a, b and c". */
function joined(words: string[]): string {
  return words.length < 2
    ? words.join('')
    : `${words.slice(0, -1).join(', ')} and ${words[words.length - 1]}`
}
