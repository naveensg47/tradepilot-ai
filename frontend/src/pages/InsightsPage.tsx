import { DecisionAudit } from '../components/DecisionAudit'
import { PageTabs } from '../components/PageTabs'
import { AUTOPILOT_TABS } from '../lib/areas'
import { WorkspaceTitle, DeskLink, MixBar } from '../components/Workspace'
import { useQuery } from '@tanstack/react-query'
import { Suspense, useState } from 'react'
import { NavLink, Outlet, useLocation, useParams } from 'react-router'
import { fetchDecisions } from '../api/insightsApi'
import type { DecisionOutcome } from '../api/insightsTypes'
import { DecisionTiming } from '../components/DecisionTiming'
import { callTime, durationText, orderDecisions } from '../lib/decisionTiming'
import { FeedbackMark } from '../components/CallFeedbackButtons'
import { DecisionPill } from '../components/DecisionPill'
import { MarketClosedNote } from '../components/MarketClosedNote'
import { ScoreBadge } from '../components/ScoreBadge'
import { DateFilterBar } from '../components/DateFilterBar'
import { StrategyLine } from '../components/StrategyLine'
import { useDateFilter } from '../hooks/useDateFilter'
import { useInstruments } from '../hooks/useInstruments'
import { useMarketClosures } from '../hooks/useMarketClosures'
import { useNow } from '../hooks/useNow'
import { listResult, notTradedLine } from '../lib/decisionResult'
import { assetName, plainHeadline, RESULT_TONE_CLASS } from '../lib/decisions'
import { whenText } from '../lib/dateFilter'
import { formatPriceToTick } from '../lib/format'
import {
  distinct,
  filterDecisions,
  NO_FILTERS,
  NO_TRADE_KIND_LABEL,
  noTradeKind,
  type InsightFilters,
  type NoTradeKind,
} from '../lib/decisionFilters'

/** Classes shared by the filter drop-downs. */
const SELECT_CLASS = 'min-w-0 rounded-md border border-slate-700 bg-slate-950 px-2 py-1.5 text-sm'

/** Reads listed: the newest ones, or with a date filter all the backend allows. */
const LATEST_READS = 200
const MOST_READS = 500

/** List filter tabs. Whether the autopilot took or blocked a signal is on the Autopilot page. */
const TABS: { label: string; outcome?: DecisionOutcome }[] = [
  { label: 'All' },
  { label: 'Trades', outcome: 'SIGNAL' },
  { label: 'No trade', outcome: 'SKIPPED' },
]

/**
 * AI Insights (/insights and /insights/:decisionId): every decision, taken or skipped, newest first
 * on the left; the selected one in full on the right. Each card is written for an everyday trader:
 * what the AI did, the prices to act on, one plain sentence of why, and the result in money. The
 * technical detail lives behind "Details" in the panel (ADR-0020). Read only; approve and reject arrive with the
 * optional approval mode in Phase 4. The list refreshes every minute until decision events are
 * pushed over SSE.
 *
 * R18 (U06) adds filters for side, candle size, the kind of no-trade (technical problem, AI chose
 * not to trade, stopped by a rule) and the exact reason, built from the reads that are loaded.
 * A finished idea shows the price it closed at: your own trade's when one was placed and got in,
 * else the paper one, and the line says which (ADR-0020, amendment 1).
 * An idea that was not traded also says why (amendment 2).
 * The date filter (ADR-0117) asks the backend for the reads of those days.
 * While a market is closed the AI does not read it, so nothing is listed; one note on top says until
 * when (ADR-0119, amendment 1).
 */
export function InsightsPage() {
  const [tab, setTab] = useState(0)
  const [symbol, setSymbol] = useState('')
  const outcome = TABS[tab].outcome
  const now = useNow(30_000)
  const instruments = useInstruments()
  const symbols = Object.keys(instruments)
  const closures = useMarketClosures().filter((c) => !symbol || c.symbol === symbol)
  const selectedId = Number(useParams().decisionId)
  const dates = useDateFilter()
  // Opening a read must keep the chosen dates, which live in the address.
  const { search: address } = useLocation()
  const limit = dates.active ? MOST_READS : LATEST_READS
  const decisions = useQuery({
    queryKey: ['insights', 'decisions', { symbol, outcome, limit, ...dates.range }],
    queryFn: () => fetchDecisions({ symbol: symbol || undefined, outcome, limit, ...dates.range }),
    refetchInterval: 60_000,
  })
  const [slowest, setSlowest] = useState(false)
  const list = decisions.data ?? []
  const [search, setSearch] = useState('')
  const [filters, setFilters] = useState<InsightFilters>(NO_FILTERS)
  const term = search.trim().toLowerCase()
  const ordered = orderDecisions(
    filterDecisions(list, filters).filter((d) =>
      [
        d.symbol,
        assetName(d.symbol),
        String(d.id),
        d.skipReason?.replaceAll('_', ' '),
        d.aiSummary,
      ].some((v) => v?.toLowerCase().includes(term)),
    ),
    slowest,
  )
  const signals = ordered.filter((d) => d.outcome === 'SIGNAL').length
  const skipped = ordered.filter((d) => d.outcome === 'SKIPPED').length

  return (
    <div className="space-y-4">
      <WorkspaceTitle area="Autopilot" title="AI Insights">
        <DeskLink to="/review/decisions">Practice record</DeskLink>
      </WorkspaceTitle>
      <PageTabs label="Autopilot" tabs={AUTOPILOT_TABS} />
      <MarketClosedNote closures={closures} />
      <DecisionAudit />
      <DateFilterBar label="Read dates" state={dates} />
      {dates.active && list.length >= MOST_READS && (
        <p className="text-xs text-amber-300">
          Only the newest {MOST_READS} reads {dates.phrase} are listed. Pick fewer days to see the
          rest.
        </p>
      )}
      {decisions.isSuccess && list.length > 0 && (
        <section className="surface decision-mix">
          <div>
            <p className="eyebrow">Current selection</p>
            <strong>
              {ordered.length} of {list.length} reads
            </strong>
          </div>
          <MixBar
            label="Filtered decision outcomes"
            items={[
              { title: 'Signals', count: signals, color: '#41dbb0' },
              { title: 'Skipped', count: skipped, color: '#96a2fa' },
            ]}
          />
          <input
            className="desk-search"
            type="search"
            aria-label="Search decisions"
            placeholder="Symbol, ID, reason or summary"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </section>
      )}
      {list.length > 0 && ordered.length === 0 && (
        <p role="status">
          No matching reads.{' '}
          <button
            className="desk-link"
            onClick={() => {
              setSearch('')
              setFilters(NO_FILTERS)
            }}
          >
            Clear search and filters
          </button>
        </p>
      )}
      <div className="grid gap-4 lg:grid-cols-[minmax(18rem,0.8fr)_minmax(0,1.55fr)]">
        <section aria-label="Decisions" className="decisions-list min-w-0 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div role="tablist" className="flex flex-wrap gap-1">
              {TABS.map((t, i) => (
                <button
                  key={t.label}
                  type="button"
                  role="tab"
                  aria-selected={i === tab}
                  onClick={() => setTab(i)}
                  className={`rounded-md px-2.5 py-1 text-sm ${
                    i === tab ? 'bg-sky-500/20 text-sky-200' : 'text-slate-400 hover:bg-slate-800'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>
            <select
              aria-label="Instrument"
              value={symbol}
              onChange={(e) => setSymbol(e.target.value)}
              className="rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm"
            >
              <option value="">All instruments</option>
              {symbols.map((s) => (
                <option key={s} value={s}>
                  {s}
                </option>
              ))}
            </select>
          </div>

          <div role="group" aria-label="More filters" className="grid grid-cols-2 gap-2">
            <select
              aria-label="Side"
              value={filters.side}
              onChange={(e) =>
                setFilters({ ...filters, side: e.target.value as InsightFilters['side'] })
              }
              className={SELECT_CLASS}
            >
              <option value="">Buy or sell</option>
              <option value="LONG">Buy only</option>
              <option value="SHORT">Sell only</option>
            </select>
            <select
              aria-label="Candle size"
              value={filters.timeframe}
              onChange={(e) => setFilters({ ...filters, timeframe: e.target.value })}
              className={SELECT_CLASS}
            >
              <option value="">Any candle size</option>
              {distinct(list, (d) => d.timeframe).map((tf) => (
                <option key={tf} value={tf}>
                  {tf}
                </option>
              ))}
            </select>
            <select
              aria-label="Why no trade"
              value={filters.kind}
              onChange={(e) =>
                setFilters({ ...filters, kind: e.target.value as '' | NoTradeKind, reason: '' })
              }
              className={SELECT_CLASS}
            >
              <option value="">Any reason</option>
              {(Object.keys(NO_TRADE_KIND_LABEL) as NoTradeKind[]).map((k) => (
                <option key={k} value={k}>
                  {NO_TRADE_KIND_LABEL[k]}
                </option>
              ))}
            </select>
            <select
              aria-label="Exact reason"
              value={filters.reason}
              onChange={(e) => setFilters({ ...filters, reason: e.target.value })}
              className={SELECT_CLASS}
            >
              <option value="">Any exact reason</option>
              {distinct(list, (d) => d.skipReason)
                .filter((r) => !filters.kind || noTradeKind(r) === filters.kind)
                .map((r) => (
                  <option key={r} value={r}>
                    {r.replaceAll('_', ' ').toLowerCase()}
                  </option>
                ))}
            </select>
            {filters !== NO_FILTERS && (
              <button type="button" className="desk-link" onClick={() => setFilters(NO_FILTERS)}>
                Clear filters
              </button>
            )}
          </div>

          {decisions.isPending && <p className="text-sm text-slate-400">Loading decisions…</p>}
          {decisions.error && (
            <p className="text-sm text-rose-300">
              Could not load decisions: {decisions.error.message}
            </p>
          )}
          {decisions.isSuccess && list.length === 0 && (
            <p className="text-sm text-slate-400">
              No recorded decisions{dates.active && ` ${dates.phrase}`} match these filters.
            </p>
          )}

          <ul className="max-h-[46vh] lg:max-h-[70vh] space-y-2 overflow-y-auto pr-1">
            {ordered.map((d) => {
              const duration = callTime(d)
              const price = (value: string | null | undefined) =>
                formatPriceToTick(value, instruments[d.symbol]?.tickSize)
              const result = listResult(d, price)
              const notTraded = notTradedLine(d)
              return (
                <li key={d.id}>
                  <NavLink
                    to={{ pathname: `/insights/${d.id}`, search: address }}
                    className={`block rounded-lg border p-3 ${
                      d.id === selectedId
                        ? 'border-sky-500 bg-slate-900'
                        : 'border-slate-800 bg-slate-900/60 hover:border-slate-600'
                    }`}
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="flex flex-wrap items-center gap-2 font-medium">
                        {assetName(d.symbol)}
                        <DecisionPill decision={d} />
                        <ScoreBadge score={d.checklistScore} />
                        <FeedbackMark decisionId={d.id} />
                      </span>
                      <span className="text-xs text-slate-500">{whenText(d.decidedAt, now)}</span>
                    </div>
                    <p className="mt-1 text-sm text-slate-200">{plainHeadline(d, price)}</p>
                    <StrategyLine strategy={d.strategy} small className="mt-1" />
                    {noTradeKind(d.skipReason) === 'TECHNICAL' && (
                      <p className="mt-1 text-xs text-amber-300">
                        Technical problem, not the AI saying no
                      </p>
                    )}
                    {duration != null && (
                      <p className="mt-1 text-xs text-slate-500 tabular-nums">
                        AI call · {durationText(duration)}
                      </p>
                    )}
                    {d.aiSummary && (
                      <p className="mt-1 line-clamp-2 text-sm text-slate-400">{d.aiSummary}</p>
                    )}
                    {notTraded && <p className="mt-1 text-xs text-amber-200">{notTraded}</p>}
                    {result && (
                      <p className={`mt-1 text-xs ${RESULT_TONE_CLASS[result.tone]}`}>
                        {result.text}
                      </p>
                    )}
                  </NavLink>
                </li>
              )
            })}
          </ul>
          {decisions.isSuccess && list.length > 0 && (
            <DecisionTiming rows={list} slowest={slowest} onSort={setSlowest} />
          )}
        </section>
        <Suspense fallback={null}>
          <Outlet />
        </Suspense>
      </div>
    </div>
  )
}

/** Right-hand placeholder on /insights before a decision is chosen. */
export function NoDecisionSelected() {
  return (
    <section className="flex items-center justify-center rounded-xl border border-dashed border-slate-800 p-8 text-slate-400">
      Choose a decision to see what the AI did and why.
    </section>
  )
}
