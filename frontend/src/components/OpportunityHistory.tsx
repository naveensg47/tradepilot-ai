import { useNow } from '../hooks/useNow'
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchDayReplay } from '../api/reportsApi'
import { yesterday } from '../lib/dayReplay'
import { opportunityHistory } from '../lib/opportunityHistory'
import { formatPriceToTick } from '../lib/format'

export function OpportunityHistory({
  symbol,
  tick,
  initialFilter = 'All',
}: {
  symbol: string
  tick?: string
  initialFilter?: string
}) {
  const today = yesterday(useNow(30000) + 86400000)
  const [date, setDate] = useState(today)
  const [filter, setFilter] = useState(initialFilter)
  const replay = useQuery({
    queryKey: ['reports', 'day-replay', symbol, date],
    queryFn: () => fetchDayReplay(symbol, date),
    enabled: !!date && date <= today,
    staleTime: 0,
  })
  const day = replay.data
  if (!date || date > today)
    return (
      <button className="text-sky-300" onClick={() => setDate(today)}>
        Reset date to today
      </button>
    )
  const rows = day?.symbol === symbol && day.date === date ? opportunityHistory(day) : []
  const visible = rows.filter(
    (r) => filter === 'All' || r.state === filter || (filter === 'Missed' && r.missed),
  )
  return (
    <section
      aria-label="Recorded opportunities"
      className="space-y-3 rounded-xl border border-slate-800 bg-slate-900/60 p-3 text-xs text-slate-300"
    >
      <div className="flex flex-wrap gap-2">
        <input
          aria-label="Opportunity date"
          type="date"
          max={today}
          className="min-w-0 rounded bg-slate-950 p-2"
          value={date}
          onChange={(e) => setDate(e.target.value)}
        />
        <select
          aria-label="Opportunity state"
          className="rounded bg-slate-950 p-2"
          value={filter}
          onChange={(e) => setFilter(e.target.value)}
        >
          {[
            'All',
            'Armed',
            'Confirmed',
            'Missed',
            'Invalidated',
            'Expired',
            'Replaced',
            'Unknown',
          ].map((f) => (
            <option key={f}>{f}</option>
          ))}
        </select>
        <button
          className="text-cyan-300"
          disabled={replay.isFetching}
          onClick={() => void replay.refetch()}
        >
          Refresh
        </button>
      </div>
      <p>
        Recorded plans · IST · separate from current chart levels. Confirmation is a trigger. Missed
        means a linked entry went unfilled.
      </p>
      {replay.isFetching ? (
        <p>Loading recorded plans…</p>
      ) : replay.isError || day?.symbol !== symbol || day.date !== date ? (
        <p role="alert">Plan history unavailable</p>
      ) : (
        <>
          {day.note && <p className="text-amber-300">{day.note}</p>}
          <p>
            {visible.length} of {rows.length} plans · snapshot{' '}
            {new Date(replay.dataUpdatedAt).toLocaleTimeString('en-GB', {
              timeZone: 'Asia/Kolkata',
            })}{' '}
            IST
          </p>
          <ul className="divide-y divide-slate-800">
            {visible.map(({ plan: p, state, missed, filled, linked, whatIf, whatIfR, shadow }) => (
              <li key={p.id} className="space-y-1 py-3">
                <div className="flex flex-wrap justify-between gap-2">
                  <strong className="text-slate-100">
                    #{p.id} · {p.direction} · {state}
                  </strong>
                  <span>
                    {new Date(p.createdAt).toLocaleTimeString('en-GB', {
                      timeZone: 'Asia/Kolkata',
                    })}
                  </span>
                </div>
                {missed && <p className="text-amber-300">Missed entry</p>}
                {filled && <p className="text-emerald-300">Entry recorded</p>}
                <p className="font-mono">
                  Trigger {formatPriceToTick(String(p.trigger), tick)} · Stop{' '}
                  {formatPriceToTick(String(p.stop), tick)}
                </p>
                <details>
                  <summary className="cursor-pointer text-sky-300">Plan and event history</summary>
                  <p>{p.reason}</p>
                  {whatIf && (
                    <p className="text-cyan-300">
                      Simulated through expiry · {whatIf}{' '}
                      {whatIfR != null && whatIfR.toFixed(2) + ' R'}
                    </p>
                  )}
                  {shadow && <p>Shadow retest · {shadow.state.replaceAll('_', ' ')}</p>}
                  <ol className="mt-2 space-y-1">
                    {linked.map((event, i) => (
                      <li key={i} className="border-l border-sky-800 pl-2">
                        <time dateTime={event.at}>
                          {new Date(event.at).toLocaleTimeString('en-GB', {
                            timeZone: 'Asia/Kolkata',
                          })}
                        </time>{' '}
                        · {event.text}
                      </li>
                    ))}
                  </ol>
                  {p.closedDetail && <p>{p.closedDetail}</p>}
                </details>
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  )
}
