import type { SecondLookGroup, SecondLookMarket, SkippedTrade } from '../api/secondLookTypes'

/** Fewer decided skips than this prove nothing either way. */
export const MIN_DECIDED = 10

/** Trades of a group whose result is known. */
export function decided(group: SecondLookGroup): number {
  return group.won + group.lost + group.ranOut
}

/** Points without a sign, at most one decimal. */
function size(points: number): string {
  return Math.abs(points).toLocaleString('en-US', { maximumFractionDigits: 1 })
}

/** How a group ended, for example "2 won, 5 lost, 1 still open"; "none yet" for an empty one. */
export function groupLine(group: SecondLookGroup): string {
  if (group.total === 0) return 'none yet'
  const open = group.total - decided(group)
  return [
    group.won > 0 && `${group.won} won`,
    group.lost > 0 && `${group.lost} lost`,
    group.ranOut > 0 && `${group.ranOut} went nowhere`,
    open > 0 && `${open} still open`,
  ]
    .filter(Boolean)
    .join(', ')
}

/**
 * Whether skipping helped on one market: points the skipped trades would have lost are saved. Null
 * until one is decided.
 *
 * @param market the market's looks
 */
export function savedLine(market: SecondLookMarket): { text: string; good: boolean } | null {
  if (decided(market.skipped) === 0) return null
  const points = Number(market.skipped.points)
  const early = decided(market.skipped) < MIN_DECIDED ? ' so far (too few to judge)' : ''
  return points <= 0
    ? { text: `Skipping saved ${size(points)} points${early}`, good: true }
    : { text: `Skipping missed ${size(points)} points${early}`, good: false }
}

/** What a skipped trade would have done. */
export function skippedLine(trade: SkippedTrade): string {
  if (trade.outcome === null || trade.points === null) return 'Still being followed'
  const points = Number(trade.points)
  return points > 0
    ? `Would have won ${size(points)} points`
    : `Would have lost ${size(points)} points`
}
