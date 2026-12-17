/**
 * Why a signal was blocked, by kind (U05): a data or exchange problem is not the trader's limit,
 * and neither is the AI's own choice. The Autopilot page names the kind so the three never blur.
 */
export type BlockKind = 'DATA' | 'LIMIT' | 'STOPPED'

/** Veto codes caused by missing or late data, or an exchange not yet checked. */
const DATA = new Set(['STALE_DECISION', 'NO_LIVE_PRICE', 'EXCHANGE_NOT_VERIFIED'])

/** Veto codes where trading is stopped by the trader or the day's lock. */
const STOPPED = new Set(['KILLED', 'LOCKED_FOR_DAY', 'PAUSED'])

/**
 * The kind of one veto code; anything else is one of the trader's limits.
 *
 * @param code the backend's veto code
 */
export function blockKind(code: string): BlockKind {
  if (DATA.has(code)) return 'DATA'
  if (STOPPED.has(code)) return 'STOPPED'
  return 'LIMIT'
}

/** Words for each kind, shown on the blocked pill. */
export const BLOCK_LABELS: Readonly<Record<BlockKind, string>> = {
  DATA: 'Blocked: data problem',
  STOPPED: 'Blocked: trading stopped',
  LIMIT: 'Blocked by your limits',
}

/**
 * The pill for a blocked signal: a data problem wins, because it means the limits were never the
 * question; then a stop; then the limits.
 *
 * @param codes every veto code on the check
 */
export function blockLabel(codes: string[]): string {
  const kinds = new Set(codes.map(blockKind))
  if (kinds.has('DATA')) return BLOCK_LABELS.DATA
  if (kinds.has('STOPPED')) return BLOCK_LABELS.STOPPED
  return BLOCK_LABELS.LIMIT
}
