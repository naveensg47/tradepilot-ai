import type { FeedStatus } from '../api/types'
import type { StreamConnection } from '../hooks/useLivePrices'

/** Visual style and wording of one badge state. */
export interface BadgeLook {
  label: string
  dot: string
  pulse: boolean
}

/**
 * Chooses the badge for the combined state: first the browser-to-backend link, then the
 * backend-to-Delta feed.
 */
export function describeFeed(
  status: FeedStatus | undefined,
  connection: StreamConnection,
): BadgeLook {
  if (connection === 'error') {
    return { label: 'Backend unreachable', dot: 'bg-rose-500', pulse: false }
  }
  if (connection === 'connecting' || !status) {
    return { label: 'Connecting…', dot: 'bg-slate-400', pulse: true }
  }
  switch (status.state) {
    case 'CONNECTED':
      return { label: 'Prices live', dot: 'bg-emerald-500', pulse: true }
    case 'CONNECTING':
      return { label: 'Connecting to Delta', dot: 'bg-amber-400', pulse: true }
    case 'RECONNECTING':
      return { label: 'Reconnecting to Delta', dot: 'bg-amber-400', pulse: true }
    case 'STOPPED':
      return { label: 'Feed stopped', dot: 'bg-slate-500', pulse: false }
  }
}
