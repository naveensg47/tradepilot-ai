import { useState } from 'react'
import { Link, NavLink, useParams } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { fetchDecisions } from '../api/insightsApi'
import { DateFilterBar } from '../components/DateFilterBar'
import { useDateFilter } from '../hooks/useDateFilter'
import { useInstruments } from '../hooks/useInstruments'
import { useNow } from '../hooks/useNow'
import { OpportunityHistory } from '../components/OpportunityHistory'
import { OpportunityFunnelSection } from '../components/OpportunityFunnelSection'
import { ForwardDesk } from '../components/ForwardDesk'
import { DecisionReview } from '../components/DecisionReview'
import { Journal, Risk } from './ReviewAccount'
import { StrategyComparison } from './StrategyComparison'
import { WalkReview } from './WalkReview'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'

const tabs = [
  ['decisions', 'AI calls and practice record'],
  ['missed', 'Missed opportunities'],
  ['journal', 'Trade journal'],
  ['risk', 'Risk center'],
  ['lab', 'Strategy lab'],
]
/**
 * Review desk (/review/:view): AI calls with the practice record next to them, missed
 * opportunities, the trade journal, the risk center and the strategy lab. Wording is plain
 * language for traders (R18): "AI calls and practice record" rather than decision observatory.
 */
export default function ReviewPage() {
  const { view } = useParams()
  const current = tabs.find((t) => t[0] === view) ?? tabs[0]
  const [symbol, setSymbol] = useState('XAUTUSD')
  const tick = useInstruments()[symbol]?.tickSize
  const status = useAutopilotStatus()
  const now = useNow(5000)
  return (
    <div className="space-y-4 text-sm">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <p className="text-xs tracking-widest text-cyan-300 uppercase">Review desk</p>
          <h1 className="text-2xl font-bold">{current[1]}</h1>
        </div>
        <span className="rounded border border-slate-700 px-3 py-1 text-xs">
          Current mode ·{' '}
          {!status.data || status.isError || now - status.dataUpdatedAt > 30000
            ? 'Unavailable'
            : status.data.mode}
        </span>
      </header>
      <nav aria-label="Review workspaces" className="review-tabs flex flex-wrap gap-1">
        {tabs.map(([key, label]) => (
          <NavLink
            key={key}
            to={'/review/' + key}
            className={
              'rounded-md px-3 py-2 ' +
              (key === current[0]
                ? 'bg-cyan-400/15 text-cyan-200'
                : 'text-slate-400 hover:text-white')
            }
          >
            {label}
          </NavLink>
        ))}
      </nav>
      {['decisions', 'missed'].includes(current[0]) && (
        <div className="flex items-center gap-4">
          <select
            aria-label="Review instrument"
            className="rounded bg-slate-900 p-2"
            value={symbol}
            onChange={(e) => setSymbol(e.target.value)}
          >
            <option>XAUTUSD</option>
            <option>BTCUSD</option>
          </select>
          <Link className="text-sky-300" to={'/markets/' + symbol}>
            Instrument chart →
          </Link>
        </div>
      )}
      {current[0] === 'decisions' ? (
        <Observatory key={symbol} symbol={symbol} />
      ) : current[0] === 'missed' ? (
        <div className="grid gap-4 xl:grid-cols-2">
          <div className="desk">
            <h2>Recorded plans · {symbol}</h2>
            <OpportunityHistory key={symbol} symbol={symbol} tick={tick} initialFilter="Missed" />
            <Link to="/replay">Open chronological replay →</Link>
          </div>
          <div className="desk">
            <h2>From idea to trade · all instruments · this week</h2>
            <OpportunityFunnelSection period="week" />
          </div>
        </div>
      ) : current[0] === 'journal' ? (
        <Journal />
      ) : current[0] === 'risk' ? (
        <Risk />
      ) : (
        <>
          <WalkReview market={symbol} setMarket={setSymbol} />
          <StrategyComparison instrument={symbol} onMarket={setSymbol} />
        </>
      )}
    </div>
  )
}
/** AI calls for one instrument, filterable by reason, beside its practice record. */
function Observatory({ symbol }: { symbol: string }) {
  const dates = useDateFilter()
  const limit = dates.active ? 500 : 200
  const q = useQuery({
    queryKey: ['insights', 'decisions', { symbol, limit, ...dates.range }],
    queryFn: () => fetchDecisions({ symbol, limit, ...dates.range }),
    refetchInterval: 60000,
  })
  const [filter, setFilter] = useState('All')
  const rows = (q.data ?? []).filter((r) => r.symbol === symbol)
  const reasons = new Map<string, number>()
  for (const d of rows) {
    const reason = d.skipReason ?? d.outcome
    reasons.set(reason, (reasons.get(reason) ?? 0) + 1)
  }
  const list = rows.filter((d) => filter === 'All' || (d.skipReason ?? d.outcome) === filter)
  return (
    <div className="grid gap-4 xl:grid-cols-[minmax(0,1.15fr)_minmax(0,1fr)]">
      <section className="desk space-y-3">
        <h2>
          AI calls ·{' '}
          {dates.active && rows.length < limit
            ? `${rows.length} ${dates.phrase}`
            : `newest ${rows.length}`}
        </h2>
        <DateFilterBar label="Call dates" state={dates} />
        {q.isError ? (
          <p role="alert">The AI calls could not be loaded.</p>
        ) : !q.data ? (
          <p>Loading…</p>
        ) : (
          <>
            <select
              aria-label="Filter by reason"
              value={filter}
              onChange={(e) => setFilter(e.target.value)}
            >
              <option value="All">All reasons</option>
              {[...reasons]
                .sort((a, b) => b[1] - a[1])
                .map(([k, n]) => (
                  <option key={k} value={k}>
                    {k === 'SIGNAL' ? 'Trade ideas' : k.replaceAll('_', ' ').toLowerCase()} · {n}
                  </option>
                ))}
            </select>
            <DecisionReview
              key={filter + String(!!list.length) + dates.phrase}
              list={list}
              matching={[]}
            />
            <Link to="/insights">All decisions and call timing →</Link>
          </>
        )}
      </section>
      <div className="desk">
        <ForwardDesk symbol={symbol} />
      </div>
    </div>
  )
}
