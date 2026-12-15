/**
 * Day replay playback (ADR-0066): what the chart shows at a moment of a past day. Pure functions,
 * so the player component only moves a clock and the rules here are unit tested.
 */
import type {
  DayReplay,
  ReplayEvent,
  ReplayEventKind,
  ReplayPlan,
  ReplayTrade,
} from '../api/dayReplayTypes'
import type { Bar, ChartLevel, ChartMarker, PlanZone } from './candles'

/** Playback speeds offered: market seconds per real second. 10x is the default. */
export const SPEEDS = [10, 60, 300, 1200] as const

/** A playback speed. */
export type Speed = (typeof SPEEDS)[number]

/** Everything the chart shows at one moment. */
export interface ReplayFrame {
  /** Candles that had opened by the moment; a prefix of the day's candles (same objects). */
  bars: Bar[]
  /** Armed plans' trigger, stop and first target; an open trade's entry, stop and targets. */
  levels: ChartLevel[]
  /** Entries, targets and exits as markers; other moments as dots with their text on hover. */
  markers: ChartMarker[]
  /** The open trade's risk and reward zone, or null. */
  zone: PlanZone | null
  /** Index of the latest moment at or before the clock in {@link DayReplay.events}, or -1. */
  current: number
}

/** Plain titles for each kind of moment, for the timeline. */
export const EVENT_LABELS: Record<ReplayEventKind, { icon: string; title: string }> = {
  PLAN: { icon: '🗺️', title: 'AI plan' },
  TRIGGER: { icon: '⚡', title: 'Trigger reached' },
  PLAN_ENDED: { icon: '⌛', title: 'Plan ended' },
  ENTRY: { icon: '🟢', title: 'Entered' },
  ENTRY_MISSED: { icon: '⚪', title: 'Entry not filled' },
  TARGET: { icon: '🎯', title: 'Target reached' },
  EXIT: { icon: '🏁', title: 'Closed' },
}

/** Plain words for a plan's "what if it had run to expiry". */
export const WHAT_IF_LABELS: Record<string, string> = {
  WIN: 'would have won',
  LOSS: 'would have lost',
  NOT_TRIGGERED: 'price never reached the trigger',
  STOPPED_FIRST: 'stop traded before the trigger',
  CHASED: 'price ran past; not chased',
  STILL_OPEN: 'still open at the end',
  NO_DATA: 'no candles to replay',
}

/** Seconds since 1970 from an ISO time. */
export function seconds(iso: string): number {
  return Math.floor(Date.parse(iso) / 1000)
}

/**
 * Seconds to add to a UTC time so the chart, which labels times as UTC, shows the trader's clock
 * (IST is +19,800). Taken at the start of the day; India has no daylight saving.
 *
 * @param day the day
 */
export function displayOffset(day: DayReplay): number {
  const from = new Date(day.from)
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: day.zone,
    hourCycle: 'h23',
    year: 'numeric',
    month: 'numeric',
    day: 'numeric',
    hour: 'numeric',
    minute: 'numeric',
    second: 'numeric',
  }).formatToParts(from)
  const get = (type: string) => Number(parts.find((p) => p.type === type)?.value ?? 0)
  const local = Date.UTC(get('year'), get('month') - 1, get('day'), get('hour'), get('minute'))
  return Math.round((local - from.getTime()) / 1000)
}

/**
 * The day's candles as chart bars in the trader's clock (see {@link displayOffset}), made once per
 * day so every frame can hand the chart a prefix of the same objects (the chart then appends
 * instead of redrawing).
 */
export function toReplayBars(day: DayReplay): Bar[] {
  const offset = displayOffset(day)
  return day.candles.map((c) => ({ ...c, time: c.time + offset, volume: 0 }))
}

/** Length of one candle in seconds: 60 for 1m, 300 for 5m. */
export function candleSeconds(day: DayReplay): number {
  return day.candleSize === '5m' ? 300 : 60
}

/**
 * Where playback starts: an hour before the first moment, so a quiet night is skipped, but never
 * before the day starts.
 */
export function startClock(day: DayReplay): number {
  const from = seconds(day.from)
  if (day.events.length === 0) {
    return from
  }
  return Math.max(from, seconds(day.events[0].at) - 3600)
}

/**
 * The time of the next moment after the clock, or null when none is left.
 *
 * @param day the day
 * @param clock seconds since 1970
 */
export function nextMoment(day: DayReplay, clock: number): number | null {
  for (const e of day.events) {
    const at = seconds(e.at)
    if (at > clock) {
      return at
    }
  }
  return null
}

/**
 * What the chart shows at a moment.
 *
 * @param day the day
 * @param bars {@link toReplayBars} of the day (in the trader's clock)
 * @param clock seconds since 1970
 */
export function frameAt(day: DayReplay, bars: Bar[], clock: number): ReplayFrame {
  const step = candleSeconds(day)
  // Bars, markers and zones are in the trader's clock; the clock and the events are real time.
  const offset = displayOffset(day)
  const shown = bars.slice(0, countAtOrBefore(bars, clock + offset))
  const plansById = new Map(day.plans.map((v) => [v.plan.id, v.plan]))
  const open = day.trades.filter((t) => isOpenAt(t, clock))
  const firedPlans = new Set(open.map((t) => t.planId).filter((id) => id != null))

  const levels: ChartLevel[] = []
  for (const view of day.plans) {
    const p = view.plan
    if (isArmedAt(p, clock) && !firedPlans.has(p.id)) {
      levels.push(...planLines(p))
    }
  }
  let zone: PlanZone | null = null
  for (const t of open) {
    const plan = t.planId == null ? undefined : plansById.get(t.planId)
    levels.push(...tradeLines(t, plan))
    if (plan && t.entryPrice) {
      zone = {
        from: floorTo(seconds(t.openedAt!), step) + offset,
        entry: Number(t.entryPrice),
        stop: Number(t.stopPrice),
        target1: plan.target1,
        lastTarget: plan.target3,
      }
    }
  }

  let current = -1
  const markers: ChartMarker[] = []
  day.events.forEach((e, i) => {
    const at = seconds(e.at)
    if (at <= clock) {
      current = i
      markers.push(marker(e, floorTo(at, step) + offset, day.trades))
    }
  })
  return { bars: shown, levels, markers, zone, current }
}

/** How many bars opened at or before the clock (bars are sorted by time). */
function countAtOrBefore(bars: Bar[], clock: number): number {
  let lo = 0
  let hi = bars.length
  while (lo < hi) {
    const mid = (lo + hi) >> 1
    if (bars[mid].time <= clock) {
      lo = mid + 1
    } else {
      hi = mid
    }
  }
  return lo
}

/** A plan is on the chart from its arming until it ended (or ran out). */
function isArmedAt(p: ReplayPlan, clock: number): boolean {
  const end = seconds(p.closedAt ?? p.expiresAt)
  return seconds(p.createdAt) <= clock && clock < end
}

/** A trade is open from its entry fill until it closed. */
function isOpenAt(t: ReplayTrade, clock: number): boolean {
  if (!t.openedAt) {
    return false
  }
  return seconds(t.openedAt) <= clock && (t.closedAt == null || clock < seconds(t.closedAt))
}

/** An armed plan: its trigger, stop and first target, hovered for the AI's reason. */
function planLines(p: ReplayPlan): ChartLevel[] {
  const side = p.direction === 'LONG' ? 'Buy' : 'Sell'
  const note = `Plan #${p.id} · conviction ${p.conviction}/5 · ${p.reason}`
  return [
    {
      price: p.trigger,
      title: `${side} at`,
      kind: p.direction === 'LONG' ? 'readyLong' : 'readyShort',
      note,
    },
    { price: p.stop, title: `#${p.id} stop`, kind: 'stop', note },
    { price: p.target1, title: `#${p.id} TP1`, kind: 'target', note },
  ]
}

/** An open trade: entry, stop and the plan's targets 1-3. */
function tradeLines(t: ReplayTrade, plan: ReplayPlan | undefined): ChartLevel[] {
  const lines: ChartLevel[] = [
    { price: Number(t.entryPrice ?? t.plannedEntry), title: 'Entry', kind: 'entry' },
    { price: Number(t.stopPrice), title: 'Stop', kind: 'stop' },
  ]
  if (plan) {
    lines.push(
      { price: plan.target1, title: 'TP1', kind: 'target' },
      { price: plan.target2, title: 'TP2', kind: 'target' },
      { price: plan.target3, title: 'TP3', kind: 'target' },
    )
  }
  return lines
}

/** Entries are arrows, targets and exits short labels, the rest dots with text on hover. */
function marker(e: ReplayEvent, time: number, trades: ReplayTrade[]): ChartMarker {
  if (e.kind === 'ENTRY') {
    const trade = trades.find((t) => t.id === e.tradeId)
    return { time, kind: trade?.direction === 'SHORT' ? 'short' : 'long', text: e.text }
  }
  if (e.kind === 'TARGET') {
    const n = /^Target (\d)/.exec(e.text)?.[1] ?? ''
    return { time, kind: 'note', text: `TP${n}` }
  }
  if (e.kind === 'EXIT') {
    const result = /([+-]\$\d[\d,]*(?:\.\d+)?)/.exec(e.text)?.[1]
    return { time, kind: 'note', text: result ? `Exit ${result}` : 'Exit' }
  }
  return { time, kind: 'step', text: e.text }
}

/** Start of the candle that holds a moment. */
function floorTo(at: number, step: number): number {
  return Math.floor(at / step) * step
}

/**
 * A moment as HH:mm in the trader's zone, for example "14:32".
 *
 * @param clock seconds since 1970
 * @param zone IANA zone, for example Asia/Kolkata
 */
export function clockText(clock: number, zone: string): string {
  return new Intl.DateTimeFormat('en-GB', {
    hour: '2-digit',
    minute: '2-digit',
    timeZone: zone,
  }).format(new Date(clock * 1000))
}

/**
 * Yesterday's date in the trader's zone, yyyy-MM-dd: the default day to replay.
 *
 * @param nowMillis current time
 * @param zone IANA zone
 */
export function yesterday(nowMillis: number, zone = 'Asia/Kolkata'): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: zone }).format(
    new Date(nowMillis - 24 * 3600 * 1000),
  )
}
