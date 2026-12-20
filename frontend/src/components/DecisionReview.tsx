import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { useState } from 'react'
import { fetchDecision } from '../api/insightsApi'
import type { DecisionSummary } from '../api/insightsTypes'

export function Thesis({ id, current }: { id: number; current?: DecisionSummary }) {
  const { data, error } = useQuery({
    queryKey: ['insights', 'decision', id],
    queryFn: () => fetchDecision(id),
    staleTime: 60000,
  })
  if (error || !data) return <p>{error ? 'Decision unavailable' : 'Loading thesis…'}</p>
  const d = data.summary
  if (!d || d.id !== id) return <p>Decision unavailable</p>
  return (
    <article className="min-w-0 space-y-1 text-xs leading-relaxed text-slate-300 [overflow-wrap:anywhere]">
      <Link to={'/insights/' + id} className="text-sky-300 underline">
        #{id} · {new Date(d.decidedAt).toLocaleString()} · {d.timeframe}
      </Link>
      <p>
        {d.direction ?? d.skipReason ?? d.outcome} · {d.regime ?? 'Unclassified'} · Conviction{' '}
        {d.conviction ?? '—'}
      </p>
      {d.entry != null && (
        <p>
          Original entry {d.entry} · Stop {d.stop} · T1 {d.target1} · R:R {d.rewardToRisk ?? '—'}
        </p>
      )}
      <p>
        {data.judgement?.reasoning ||
          data.skipDetail ||
          d.headline ||
          data.regimeReason ||
          'No explanation recorded.'}
      </p>
      <p className="text-amber-200">
        Invalidation · {data.judgement?.invalidation || 'Not recorded'}
      </p>
      {current ? (
        <p>
          Latest #{current.id} · {current.direction ?? current.skipReason ?? current.outcome} ·{' '}
          {current.regime ?? 'Unclassified'} · {new Date(current.decidedAt).toLocaleString()}
        </p>
      ) : (
        <p>
          Paper tracker · {d.signalStatus ?? '—'} {d.resultR != null && d.resultR + ' R'}
        </p>
      )}
    </article>
  )
}

export function DecisionReview({
  list,
  matching,
  time,
}: {
  list: DecisionSummary[]
  matching: DecisionSummary[]
  time?: number
}) {
  const [left, setLeft] = useState(matching[0]?.id ?? list[0]?.id)
  const [right, setRight] = useState(list.find((d) => d.id !== left)?.id)
  return (
    <div className="space-y-3 text-xs text-slate-300">
      {time != null && (
        <p>
          {new Date(time * 1000).toLocaleString()} ·{' '}
          {matching.length
            ? matching.length + ' reads in candle'
            : 'No loaded read in candle. Showing recent reads.'}
        </p>
      )}
      {!list.length && <p>No decisions available.</p>}
      {[left, right].map(
        (id, i) =>
          id != null && (
            <div key={i} className="space-y-2 border-b border-slate-700 pb-3">
              <select
                aria-label={i ? 'Reference decision' : 'Selected decision'}
                value={id}
                className="w-full bg-slate-900 p-2"
                onChange={(e) => (i ? setRight : setLeft)(Number(e.target.value))}
              >
                {!list.some((d) => d.id === id) && <option value={id}>#{id}</option>}
                {list.map((d) => (
                  <option key={d.id} value={d.id} disabled={d.id === (i ? left : right)}>
                    {matching.includes(d) ? '● ' : ''}#{d.id} ·{' '}
                    {new Date(d.decidedAt).toLocaleString()} · {d.direction ?? d.outcome}
                  </option>
                ))}
              </select>
              <Thesis id={id} />
            </div>
          ),
      )}
    </div>
  )
}
