import { useInstruments } from '../hooks/useInstruments'
import { formatPriceToTick, formatWhen } from '../lib/format'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { useState } from 'react'
import { fetchDecision } from '../api/insightsApi'
import type { DecisionSummary, MarketRegime } from '../api/insightsTypes'

/** Plain words for each kind of market. */
const REGIME_WORDS: Readonly<Record<MarketRegime, string>> = {
  TRENDING_UP: 'rising market',
  TRENDING_DOWN: 'falling market',
  RANGING: 'sideways market',
  CHAOTIC: 'wild market',
}

/** What the AI did, in plain words: "Buy", "Sell" or why it passed. */
function actionText(d: DecisionSummary): string {
  if (d.direction) return d.direction === 'LONG' ? 'Buy' : 'Sell'
  return d.skipReason ? `No trade (${d.skipReason.replaceAll('_', ' ').toLowerCase()})` : 'No trade'
}

/** The kind of market at the time, in plain words. */
function marketText(d: DecisionSummary): string {
  return d.regime ? REGIME_WORDS[d.regime] : 'market not classified'
}

export function Thesis({ id, current }: { id: number; current?: DecisionSummary }) {
  const instruments = useInstruments()
  const { data, error } = useQuery({
    queryKey: ['insights', 'decision', id],
    queryFn: () => fetchDecision(id),
    staleTime: 60000,
  })
  if (error || !data) return <p>{error ? 'Decision unavailable' : 'Loading thesis…'}</p>
  const d = data.summary
  if (!d || d.id !== id) return <p>Decision unavailable</p>
  const price = (p: string | null) => formatPriceToTick(p, instruments[d.symbol]?.tickSize)
  return (
    <article className="min-w-0 space-y-1 text-xs leading-relaxed text-slate-300 [overflow-wrap:anywhere]">
      <Link to={'/insights/' + id} className="text-sky-300 underline">
        #{id} · {formatWhen(d.decidedAt)} · {d.timeframe}
      </Link>
      <p>
        {actionText(d)} · {marketText(d)} · Confidence {d.conviction ?? '—'} of 5
      </p>
      {d.entry != null && (
        <p>
          Planned entry {price(d.entry)} · Stop {price(d.stop)} · TP1 {price(d.target1)} · Reward to
          risk {d.rewardToRisk ?? '—'}
        </p>
      )}
      <p>
        {data.judgement?.reasoning ||
          data.skipDetail ||
          d.headline ||
          data.regimeReason ||
          'No explanation recorded.'}
      </p>
      <p className="text-amber-200">Wrong if · {data.judgement?.invalidation || 'not recorded'}</p>
      {current ? (
        <p>
          Newest read #{current.id} · {actionText(current)} · {marketText(current)} ·{' '}
          {formatWhen(current.decidedAt)}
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
          {formatWhen(time * 1000)} ·{' '}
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
                    {matching.includes(d) ? '● ' : ''}#{d.id} · {formatWhen(d.decidedAt)} ·{' '}
                    {d.direction ?? d.outcome}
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
