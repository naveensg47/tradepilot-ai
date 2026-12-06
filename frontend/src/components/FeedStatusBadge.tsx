import type { FeedStatus } from '../api/types'
import type { StreamConnection } from '../hooks/useLivePrices'
import { describeFeed } from '../lib/feedStatus'

/** Props of {@link FeedStatusBadge}. */
interface FeedStatusBadgeProps {
  status: FeedStatus | undefined
  connection: StreamConnection
}

/** Small pill showing whether prices are live. */
export function FeedStatusBadge({ status, connection }: FeedStatusBadgeProps) {
  const look = describeFeed(status, connection)
  return (
    <span
      role="status"
      className="inline-flex items-center gap-2 rounded-full border border-slate-700 bg-slate-900 px-3 py-1 text-sm text-slate-200"
    >
      <span className="relative flex size-2.5">
        {look.pulse && (
          <span
            className={`absolute inline-flex size-full animate-ping rounded-full opacity-60 ${look.dot}`}
          />
        )}
        <span className={`relative inline-flex size-2.5 rounded-full ${look.dot}`} />
      </span>
      {look.label}
    </span>
  )
}
