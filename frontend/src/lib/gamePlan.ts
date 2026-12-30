import type { GamePlanCard, GamePlanMarket, GamePlanMoment } from '../api/gamePlanTypes'
import { clockTime, dayAndTime, isToday } from './openingBell'

/**
 * Plain words for the morning game plan card (ADR-0080). Pure functions so the wording is tested
 * without rendering.
 */

/** The lean in plain words. */
export const LEAN_LABEL: Readonly<Record<GamePlanMarket['lean'], string>> = {
  UP: 'Leaning up',
  DOWN: 'Leaning down',
  WAIT: 'No side yet',
}

/** Badge colour of each lean. */
export const LEAN_CLASS: Readonly<Record<GamePlanMarket['lean'], string>> = {
  UP: 'bg-emerald-500/15 text-emerald-200',
  DOWN: 'bg-rose-500/15 text-rose-200',
  WAIT: 'bg-slate-800 text-slate-300',
}

/** What the lean means for the autopilot today. */
export const LEAN_HINT: Readonly<Record<GamePlanMarket['lean'], string>> = {
  UP: 'looking for buys',
  DOWN: 'looking for sells',
  WAIT: 'waiting for the market to show its hand',
}

/**
 * "US CPI 19:00, Fed speech 23:30" in the trader's zone, or "None scheduled".
 *
 * @param moments news releases or market opens
 */
export function momentsLine(moments: GamePlanMoment[]): string {
  return moments.length === 0
    ? 'None scheduled'
    : moments.map((m) => `${m.name} ${clockTime(m.at)}`).join(', ')
}

/**
 * The line shown before today's plan exists, for example "Today's plan is written at 12:30, an hour
 * before the London open."
 *
 * @param card the card's data
 * @param now the time now
 */
export function notYetLine(card: GamePlanCard, now: Date = new Date()): string {
  if (!card.enabled) {
    return 'The morning game plan is switched off.'
  }
  return `Today's plan is written at ${planTimeLocal(card, now)}, an hour before the London open.`
}

/**
 * The plan time ("07:00" in the plan's zone, for example London) as a clock time in the trader's
 * own zone, for today's date.
 *
 * @param card the card's data
 * @param now the time now
 */
export function planTimeLocal(card: GamePlanCard, now: Date = new Date()): string {
  const [h, m] = card.planTime.split(':').map(Number)
  const day = now.toLocaleDateString('en-CA', { timeZone: card.planZone })
  // Find the instant whose wall clock in the plan's zone reads h:m on that day.
  const guess = new Date(`${day}T${pad(h)}:${pad(m)}:00Z`)
  const shown = new Date(guess.toLocaleString('en-US', { timeZone: card.planZone }))
  const asUtc = new Date(guess.toLocaleString('en-US', { timeZone: 'UTC' }))
  const offset = shown.getTime() - asUtc.getTime()
  return clockTime(new Date(guess.getTime() - offset).toISOString())
}

/** Two digits. */
function pad(n: number): string {
  return String(n).padStart(2, '0')
}

/**
 * "Made at 12:30", with "· ask again after 13:05" while a new plan is not yet allowed.
 *
 * @param card the card's data (with a plan)
 */
export function madeLine(card: GamePlanCard, now: Date = new Date()): string {
  if (!card.plan) {
    return ''
  }
  const made = `Made ${isToday(card.plan.madeAt, now) ? 'at ' : ''}${dayAndTime(card.plan.madeAt, now)}`
  return card.nextRefreshAt
    ? `${made} · new plan possible after ${clockTime(card.nextRefreshAt)}`
    : made
}
