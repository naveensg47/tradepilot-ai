import { Link } from 'react-router'
import { BreadthCard } from '../components/indexes/BreadthCard'
import { IndexCard } from '../components/indexes/IndexCard'
import { LoadError, Notice } from '../components/indexes/Notice'
import { TradeRow } from '../components/indexes/TradeRow'
import { TypeCards } from '../components/indexes/TypeCards'
import { NewsNowCard } from '../components/NewsNowCard'
import { PracticeCard } from '../components/pastday/PracticeCard'
import { WorkspaceTitle } from '../components/Workspace'
import { useIndexStates, useIndexSummary, useRecentIndexTrades } from '../hooks/useIndexes'
import { useNow } from '../hooks/useNow'
import { formatWhen } from '../lib/format'
import { addTallies, oneBet, openNow, signedRupees, wonOf } from '../lib/indexes'
import { moneyTone } from '../lib/money'

/** The indexes the news card tells about. */
const INDEX_MARKETS = ['NIFTY50', 'SENSEX'] as const

/** Ended trades shown at the bottom. */
const RECENT = 6

/**
 * Home of the Zerodha account (/zerodha, ADR-0196, ADR-0199): is the market open, where do Nifty and
 * Sensex stand, what is running on paper and what did today make. There is no order button on
 * purpose: nothing here reaches a broker.
 */
export function ZerodhaHomePage() {
  const now = useNow(5_000)
  const states = useIndexStates()
  const trades = useRecentIndexTrades()
  const summary = useIndexSummary()
  const first = states.find((s) => s.data)?.data
  const live = trades.data?.filter((t) => t.state !== 'CLOSED') ?? []
  const running = live.filter((t) => t.state === 'OPEN')
  const ended = trades.data?.filter((t) => t.state === 'CLOSED').slice(0, RECENT) ?? []
  const today = summary.data && addTallies(summary.data.types.map((t) => t.today))
  const total = summary.data && addTallies(summary.data.types.map((t) => t.total))
  const open = openNow(running)
  return (
    <div className="home-grid">
      <WorkspaceTitle area="Zerodha" title="Home">
        {first && (
          <span
            className={`text-sm font-semibold ${first.open ? 'text-emerald-300' : 'text-slate-300'}`}
          >
            {first.open
              ? 'Market open until 15:30 India time'
              : `Market closed${first.nextOpen ? `, opens ${formatWhen(first.nextOpen, now)}` : ''}`}
          </span>
        )}
      </WorkspaceTitle>

      <dl className="surface metric-strip grid grid-cols-2 gap-y-4 lg:grid-cols-4">
        <Metric
          label="Today on paper, after charges"
          value={signedRupees(today?.netRupees)}
          tone={moneyTone(today?.netRupees)}
          hint={today && wonOf(today)}
        />
        <Metric
          label="Running now"
          value={trades.data ? (running.length ? signedRupees(open.rupees) : 'None') : '–'}
          tone={running.length ? moneyTone(open.rupees) : ''}
          hint={
            running.length
              ? `${running.length} trade${running.length === 1 ? '' : 's'}, if ended now${
                  open.unpriced ? `; ${open.unpriced} without a price` : ''
                }`
              : undefined
          }
        />
        <Metric
          label="Since the start, after charges"
          value={signedRupees(total?.netRupees)}
          tone={moneyTone(total?.netRupees)}
          hint={total && wonOf(total)}
        />
        <Metric
          label="India VIX"
          value={first?.vix == null ? '–' : first.vix.toFixed(1)}
          hint="Higher means bigger moves and dearer options"
        />
      </dl>

      <NewsNowCard markets={INDEX_MARKETS} now={now} />
      <PracticeCard account="ZERODHA" />

      {oneBet(live) && (
        <Notice>
          Nifty and Sensex move almost together. Running trades in both that go the same way are one
          bet, not two.
        </Notice>
      )}

      <div className="grid gap-4 lg:grid-cols-2">
        {states.map((s, i) =>
          s.data ? (
            <IndexCard key={s.data.market} state={s.data} now={now} />
          ) : (
            <section key={i} className="surface p-5 text-sm text-slate-400">
              {s.isError ? <LoadError what="the prices" /> : 'Loading prices…'}
            </section>
          ),
        )}
      </div>

      {summary.isError && !summary.data && <LoadError what="the results" />}
      {summary.data && <TypeCards summary={summary.data} />}

      <section aria-label="Paper trades" className="surface home-panel p-4">
        <div className="mb-2 flex items-center justify-between gap-2">
          <h2 className="card-title">Paper trades</h2>
          <Link to="/zerodha/trades" className="text-sm text-sky-300 hover:underline">
            All trades →
          </Link>
        </div>
        {trades.isPending && <p className="text-sm text-slate-400">Loading…</p>}
        {trades.isError && !trades.data && <LoadError what="the trades" />}
        {trades.data && live.length + ended.length === 0 && (
          <p className="text-sm text-slate-400">
            No trade yet. The app looks for trades while the market is open.
          </p>
        )}
        <ul className="divide-y divide-slate-800/80">
          {[...live, ...ended].map((t) => (
            <TradeRow key={t.id} trade={t} />
          ))}
        </ul>
      </section>
      <BreadthCard />
    </div>
  )
}

/** One big number with a small line under it. */
function Metric({
  label,
  value,
  hint,
  tone = '',
}: {
  label: string
  value: string
  hint?: string
  tone?: string
}) {
  return (
    <div className="metric">
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className={`mt-1 text-2xl font-semibold tabular-nums ${tone}`}>{value}</dd>
      {hint && <dd className="mt-0.5 text-xs text-slate-500">{hint}</dd>}
    </div>
  )
}
