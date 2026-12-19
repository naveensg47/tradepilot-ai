import { useState } from 'react'
import { Link } from 'react-router'
import type { ReadyTrade } from '../api/insightsTypes'
import type { InstrumentInfo } from '../api/types'
import type { LivePrices } from '../hooks/useLivePrices'
import { useNow } from '../hooks/useNow'
import { assetName } from '../lib/decisions'
import { formatAge } from '../lib/format'
import { observePlan } from '../lib/planObservation'
import { PlanDetails, PlanSnapshot } from './PlanWatch'
import { SideBadge } from './SideBadge'

export function OpportunityQueue({
  plans,
  live,
  updatedAt,
  instruments,
}: {
  plans: ReadyTrade[]
  live: LivePrices
  updatedAt: number
  instruments: Readonly<Record<string, InstrumentInfo>>
}) {
  const now = useNow()
  const [order, setOrder] = useState('original')
  if (!Number.isFinite(updatedAt) || now - updatedAt > 60000 || updatedAt > now + 1000)
    return <p className="text-amber-300">Waiting plans out of date</p>
  const rows = plans.map((trade) => ({ trade, observation: observePlan(trade, live, now) }))
  if (order !== 'original') {
    const rank = ({ trade, observation }: (typeof rows)[number]) => {
      if (order === 'nearest') return observation.distancePct ?? Infinity
      const expiry = Date.parse(trade.expiresAt)
      return expiry > now ? expiry : Infinity
    }
    rows.sort((a, b) => rank(a) - rank(b))
  }
  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-400">
        <p>Updated {formatAge(new Date(updatedAt).toISOString(), now)} · Subject to risk checks</p>
        <select
          aria-label="Sort waiting plans"
          className="rounded border border-slate-700 bg-slate-950 p-1.5 text-slate-200"
          value={order}
          onChange={(e) => setOrder(e.target.value)}
        >
          <option value="original">Original order</option>
          <option value="nearest">Nearest trigger</option>
          <option value="expiry">Expires first</option>
        </select>
      </div>
      {order === 'nearest' && (
        <p className="mt-2 text-xs text-slate-400">
          Gap as a percentage of trigger price. Only fresh, unreached levels are ranked. Other plans
          follow.
        </p>
      )}
      <ul aria-label="Waiting plans" className="mt-3 divide-y divide-slate-800">
        {rows.map(({ trade: r, observation }) => (
          <li key={r.id} className="py-3 text-sm">
            <div className="flex flex-wrap items-center gap-2">
              <SideBadge sell={r.direction === 'SHORT'} />
              <Link className="font-semibold hover:underline" to={`/markets/${r.symbol}`}>
                {assetName(r.symbol)}
              </Link>
              <span className="ml-auto font-mono text-xs text-slate-300">AI {r.conviction}/5</span>
            </div>
            <PlanSnapshot
              trade={r}
              now={now}
              observation={observation}
              tick={instruments[r.symbol]?.tickSize}
            />
            <p className="mt-2 text-xs text-slate-300">{r.reason}</p>
            <PlanDetails trade={r} />
          </li>
        ))}
      </ul>
    </>
  )
}
