import { useState } from 'react'
import { Link, Navigate, useParams } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { fetchDecisions } from '../api/insightsApi'
import { DateFilterBar } from '../components/DateFilterBar'
import { useDateFilter } from '../hooks/useDateFilter'
import { useInstruments } from '../hooks/useInstruments'
import { OpportunityHistory } from '../components/OpportunityHistory'
import { OpportunityFunnelSection } from '../components/OpportunityFunnelSection'
import { ForwardDesk } from '../components/ForwardDesk'
import { DecisionReview } from '../components/DecisionReview'
import { Journal } from './ReviewAccount'
import { StrategyComparison } from './StrategyComparison'
import { WalkReview } from './WalkReview'
import { PageTabs, type PageTab } from '../components/PageTabs'
import { WorkspaceTitle } from '../components/Workspace'
import { AUTOPILOT_TABS, STRATEGIES_TABS, TRADES_TABS } from '../lib/areas'

/** Each look back: the area it belongs to, its title and the tabs of that area. */
const VIEWS: Record<string, { area: string; title: string; tabs: readonly PageTab[] }> = {
  decisions: {
    area: 'Strategies',
    title: 'AI calls and practice record',
    tabs: STRATEGIES_TABS,
  },
  lab: { area: 'Strategies', title: 'Strategy lab', tabs: STRATEGIES_TABS },
  missed: { area: 'Autopilot', title: 'Missed opportunities', tabs: AUTOPILOT_TABS },
  journal: { area: 'Trades', title: 'Trade journal', tabs: TRADES_TABS },
}

/**
 * The pages that look back (/review/:view): AI calls with the practice record next to them, missed
 * opportunities, the trade journal and the strategy lab. They were one "Review desk"; each is now a
 * tab of the area it is about and keeps its address (ADR-0166). The risk center is gone, because
 * Autopilot, Trades and Settings show the same, so its old address opens Autopilot.
 */
export default function ReviewPage() {
  const { view = '' } = useParams()
  const [symbol, setSymbol] = useState('XAUTUSD')
  const tick = useInstruments()[symbol]?.tickSize
  if (view === 'risk') return <Navigate to="/autopilot" replace />
  // Own keys only: an address such as /review/constructor is not a page.
  if (!Object.hasOwn(VIEWS, view)) return <Navigate to="/review/decisions" replace />
  const { area, title, tabs } = VIEWS[view]
  return (
    <div className="space-y-4 text-sm">
      <WorkspaceTitle area={area} title={title} />
      <PageTabs label={area} tabs={tabs} />
      {['decisions', 'missed'].includes(view) && (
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
      {view === 'decisions' ? (
        <Observatory key={symbol} symbol={symbol} />
      ) : view === 'missed' ? (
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
      ) : view === 'journal' ? (
        <Journal />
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
