import { useQuery } from '@tanstack/react-query'
import { fetchTrade } from '../api/autopilotApi'
import { formatAge } from '../lib/format'
import { stepText } from '../lib/trades'

/** A trade's audit log. */
export function TradeSteps({ id, now }: { id: number; now: number }) {
  const detail = useQuery({ queryKey: ['autopilot', 'trade', id], queryFn: () => fetchTrade(id) })
  if (!detail.data) {
    return <p className="mt-2 text-xs text-slate-500">Loading…</p>
  }
  return (
    <ol className="mt-2 space-y-1 border-l border-slate-700 pl-3 text-xs">
      {detail.data.events.map((e) => (
        <li key={`${e.type}-${e.at}`} className="flex gap-3">
          <span className="w-16 shrink-0 text-slate-500">{formatAge(e.at, now)}</span>
          <span className="text-slate-300">{stepText(e.type, e.detail)}</span>
        </li>
      ))}
    </ol>
  )
}
