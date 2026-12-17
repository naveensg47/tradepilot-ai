import type { OrderFlow } from '../api/types'

/**
 * Plain words for the buyers vs sellers meter (ADR-0079). Pure functions so the wording is tested
 * without rendering.
 */

/** Minutes the meter counts, at least 1. */
function minutes(flow: OrderFlow): number {
  return Math.max(1, Math.round(flow.windowSeconds / 60))
}

/** The headline: "Buyers in control", "Sellers in control", "Neither side in control" or "Too quiet to call". */
export function controlLabel(flow: OrderFlow): string {
  switch (flow.control) {
    case 'BUYERS':
      return 'Buyers in control'
    case 'SELLERS':
      return 'Sellers in control'
    case 'BALANCED':
      return 'Neither side in control'
    case 'TOO_QUIET':
      return 'Too quiet to call'
  }
}

/** Tailwind text colour of the headline. */
export function controlTone(flow: OrderFlow): string {
  switch (flow.control) {
    case 'BUYERS':
      return 'text-emerald-300'
    case 'SELLERS':
      return 'text-rose-300'
    default:
      return 'text-slate-300'
  }
}

/**
 * What the meter means for the autopilot, for example "Buys wait while sellers are in control.
 * Sells can go in." Only a side clearly in control stops the other side's entries.
 */
export function effectLine(flow: OrderFlow): string {
  switch (flow.control) {
    case 'BUYERS':
      return 'New sells wait while buyers push. Buys can go in.'
    case 'SELLERS':
      return 'New buys wait while sellers push. Sells can go in.'
    case 'BALANCED':
      return 'Both sides are trading; nothing waits because of this.'
    case 'TOO_QUIET':
      return `Fewer than enough trades in the last ${minutes(flow)} minutes to call; nothing waits.`
  }
}

/** The small print: "Last 3 minutes of real-market trading, 412 trades". */
export function windowLine(flow: OrderFlow): string {
  return `Last ${minutes(flow)} minutes of real-market trading, ${flow.trades.toLocaleString('en-US')} trades`
}
