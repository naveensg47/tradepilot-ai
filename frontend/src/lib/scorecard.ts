import type { CallResult, Prediction, ScoreLine } from '../api/insightsTypes'
import { instrumentName } from './instruments'

/** Short words for each result, for a badge. */
export const RESULT_LABELS: Readonly<Record<CallResult, string>> = {
  WAITING: 'Waiting',
  LIVE: 'In trade',
  MISSED: 'Entry missed',
  WIN: 'Won',
  LOSS: 'Lost',
  FLAT: 'Break-even',
}

/** Badge colours per result. */
export const RESULT_TONES: Readonly<Record<CallResult, string>> = {
  WAITING: 'bg-slate-700 text-slate-200',
  LIVE: 'bg-sky-500/20 text-sky-200',
  MISSED: 'bg-slate-700 text-slate-300',
  WIN: 'bg-emerald-500/20 text-emerald-200',
  LOSS: 'bg-rose-500/20 text-rose-200',
  FLAT: 'bg-slate-700 text-slate-200',
}

/**
 * A price for a call line: at most two decimals, thousands separated.
 *
 * @param value the price
 */
export function price(value: number): string {
  return value.toLocaleString('en-US', { maximumFractionDigits: 2 })
}

/**
 * Points with a sign, for example "+12.4 pts" or "−6 pts".
 *
 * @param value points, or null
 */
export function signedPoints(value: number | null): string {
  if (value === null) return '–'
  const rounded = Math.round(value * 10) / 10
  if (rounded === 0) return '0 pts'
  return `${rounded > 0 ? '+' : '−'}${Math.abs(rounded).toLocaleString('en-US')} pts`
}

/** The instrument's short name ("Gold", "Bitcoin"), or the symbol. */
export function shortName(symbol: string): string {
  return (instrumentName(symbol) ?? symbol).replace(/\s*\(.*\)$/, '')
}

/**
 * What the call predicted, in one line: "Sell Gold at 3,700 · stop 3,706 · TP 3,690 / 3,685 / 3,680".
 *
 * @param p the call
 */
export function callLine(p: Prediction): string {
  const side = p.direction === 'LONG' ? 'Buy' : 'Sell'
  return (
    `${side} ${shortName(p.symbol)} at ${price(p.entry)} · stop ${price(p.stop)} · ` +
    `TP ${price(p.target1)} / ${price(p.target2)} / ${price(p.target3)}`
  )
}

/**
 * What happened, in plain words.
 *
 * @param p the call
 */
export function outcomeLine(p: Prediction): string {
  const reached = p.bestTarget > 0 ? `reached TP${p.bestTarget}` : null
  switch (p.result) {
    case 'WAITING':
      return `Waiting for the price to reach ${price(p.entry)}`
    case 'LIVE':
      return reached
        ? `In the trade, ${reached} so far`
        : `In the trade, best so far ${signedPoints(p.bestMovePoints)}`
    case 'MISSED':
      return 'The price never came to the entry'
    case 'WIN':
      return `${reached ? `Won: ${reached}, kept` : 'Won: kept'} ${signedPoints(p.points)}`
    case 'LOSS':
      return `Lost ${signedPoints(p.points)}${p.bestMovePoints && p.bestMovePoints > 0 ? ` (was ${signedPoints(p.bestMovePoints)} at best)` : ''}`
    case 'FLAT':
      return reached ? `Closed at entry after it ${reached}` : 'Closed at the entry price'
  }
}

/**
 * The headline of a totals line: "Gold: 12 calls, 8 right, 4 wrong (67% right), +42 pts".
 *
 * @param line totals
 */
export function lineHeadline(line: ScoreLine): string {
  const name = line.symbol === 'ALL' ? 'All markets' : shortName(line.symbol)
  if (line.calls === 0) return `${name}: no calls yet`
  const rate = line.winRatePct === null ? 'no results yet' : `${Math.round(line.winRatePct)}% right`
  return (
    `${name}: ${line.calls} call${line.calls === 1 ? '' : 's'}, ${line.wins} right, ` +
    `${line.losses} wrong (${rate}), ${signedPoints(line.netPoints)}`
  )
}

/**
 * The levels of a call without the side and entry, for the second line of a row:
 * "Stop 3,694 · TP 3,710 / 3,715 / 3,720".
 *
 * @param p the call
 */
export function levelsLine(p: Prediction): string {
  return `Stop ${price(p.stop)} · TP ${price(p.target1)} / ${price(p.target2)} / ${price(p.target3)}`
}

/**
 * The share of ideas that were right, as a whole percentage, or "–" before any call has a result.
 *
 * @param line totals
 */
export function winRateText(line: ScoreLine): string {
  return line.winRatePct === null ? '–' : `${Math.round(line.winRatePct)}%`
}

/**
 * Text colour for a number of points: green when up, red when down, grey otherwise.
 *
 * @param value points, or null
 */
export function pointsTone(value: number | null): string {
  if (value === null || Math.round(value * 10) === 0) return 'text-slate-400'
  return value > 0 ? 'text-emerald-300' : 'text-rose-300'
}
