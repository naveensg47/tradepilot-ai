import type { CloseStage, CloseTrace, CloseTracePath } from '../api/reportsTypes'
import { SKIP_LABELS } from './decisions'
import { labelOf } from './opportunity'

/** Plain names for each stage (R11, ADR-0082). */
export const STAGE_LABELS: Readonly<Record<CloseStage, string>> = {
  NOT_READ: 'Not read',
  PASSED: 'AI passed',
  READ_FAILED: 'Read failed',
  WAITING: 'Idea waiting for its price',
  EXPIRED: 'Idea expired',
  REPLACED: 'Idea replaced',
  NOT_CHECKED: 'Not acted on',
  PAPER: 'Paper trade',
  VETOED: 'Blocked by a safety rule',
  SEND_FAILED: 'Order refused',
  SENT: 'Order sent, waiting for a fill',
  NOT_FILLED: 'Order not filled',
  FILLED: 'Filled',
}

/** Text colour of each stage: green for a trade, amber for a block or failure, grey otherwise. */
export function stageTone(stage: CloseStage): string {
  switch (stage) {
    case 'FILLED':
    case 'PAPER':
      return 'text-emerald-300'
    case 'VETOED':
    case 'SEND_FAILED':
    case 'READ_FAILED':
    case 'NOT_FILLED':
      return 'text-amber-300'
    case 'SENT':
    case 'WAITING':
      return 'text-sky-300'
    default:
      return 'text-slate-400'
  }
}

/**
 * The reason of a path in plain words: skip reasons and veto codes get their labels; free text
 * is shown as is.
 *
 * @param path the path
 */
export function pathReason(path: CloseTracePath): string | null {
  const reason = path.reason?.trim()
  if (!reason) return null
  if (!/^[A-Z0-9_,]+$/.test(reason)) return reason
  return reason
    .split(',')
    .filter((code) => code.length > 0)
    .map((code) => SKIP_LABELS[code] ?? labelOf(code))
    .join(', ')
}

/**
 * How many paths ended in each stage, most first.
 *
 * @param traces the traces
 */
export function stageCounts(traces: CloseTrace[]): { stage: CloseStage; count: number }[] {
  const counts = new Map<CloseStage, number>()
  for (const t of traces) {
    for (const p of t.paths) counts.set(p.stage, (counts.get(p.stage) ?? 0) + 1)
  }
  return [...counts.entries()]
    .map(([stage, count]) => ({ stage, count }))
    .sort((a, b) => b.count - a.count)
}

/**
 * The close time as local "HH:mm" (with the day when it is not today).
 *
 * @param iso the close time
 * @param now the current time
 */
export function closeTime(iso: string, now: Date = new Date()): string {
  const at = new Date(iso)
  const time = at.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false })
  if (at.toDateString() === now.toDateString()) return time
  return `${at.toLocaleDateString([], { weekday: 'short' })} ${time}`
}
