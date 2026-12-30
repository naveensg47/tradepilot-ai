import type { LevelCall, LevelCalls } from '../api/insightsTypes'

/**
 * Plain words for the AI's level calls (ADR-0122). Pure functions so the wording is tested without
 * rendering.
 */

/** What the AI expects at a level, for example "Fake breakout, then down 18 points". */
export function expectLine(call: LevelCall): string {
  const up = Number(call.target) > Number(call.level)
  const move = `${up ? 'up' : 'down'} ${trimPoints(call.points)} points`
  switch (call.expect) {
    case 'BREAK':
      return `Breaks through, then ${move}`
    case 'FAKE_BREAK':
      return `Fake breakout, then ${move}`
    case 'TURN_BACK':
      return `Turns back, then ${move}`
  }
}

/** Where the call stands now, in a few words. */
export function resultLabel(call: LevelCall): string {
  switch (call.result) {
    case 'WAITING':
      return 'Price not there yet'
    case 'AT_LEVEL':
      return 'Price got there, result still open'
    case 'RIGHT':
      return 'Right'
    case 'WRONG':
      return 'Wrong'
  }
}

/** The record in one line; honest that a coin flip would also get about half. */
export function recordLine(calls: LevelCalls): string {
  return calls.decided === 0
    ? 'No finished calls yet. Each one is checked after price reaches the level.'
    : `Last ${calls.days} days: ${calls.right} of ${calls.decided} right. Guessing gets about half.`
}

/** The newest open call for each side, resistance first: older ones are the AI's earlier view. */
export function currentCalls(calls: LevelCalls): LevelCall[] {
  return (['RESISTANCE', 'SUPPORT'] as const).flatMap((side) => {
    const newest = calls.open.find((c) => c.side === side)
    return newest ? [newest] : []
  })
}

/** Points without needless decimals: "18.40" becomes "18.4", "288.5" stays. */
function trimPoints(points: string): string {
  return String(Math.round(Number(points) * 10) / 10)
}
