import { aiDayStart } from '../lib/openingBell'
import { useQuery } from '@tanstack/react-query'
import { fetchWhyNoTrades } from '../api/autopilotApi'
import { fetchDecisions } from '../api/insightsApi'
import { useMarketClosures } from '../hooks/useMarketClosures'
import { formatUsd } from '../lib/decisions'
import { SectionHeader } from './SectionHeader'
import { CHECK_LABELS, firstBlocker, headline, resultsOf, rightNow } from '../lib/whyNoTrades'

/** How far back the report looks, in hours. */
const HOURS = 72

/** How many reasons to show per market before cutting the list. */
const TOP_REASONS = 4

/**
 * "Why no trades?" (ADR-0029): for the last three days, what happened at each candle close of
 * each market, what the safety checks said about the trade ideas, and the one thing to fix first.
 * It answers the question "why has the autopilot been quiet?" without reading logs or SQL. Under
 * each market, "Right now" says when it is waiting for busy hours or the big picture (ADR-0033).
 */
export function WhyNoTradesCard() {
  const report = useQuery({
    queryKey: ['autopilot', 'why-no-trades'],
    queryFn: () => fetchWhyNoTrades(HOURS),
    refetchInterval: 60_000,
  })
  const latest = useQuery({
    queryKey: ['insights', 'decisions', { limit: 20 }],
    queryFn: () => fetchDecisions({ limit: 20 }),
    refetchInterval: 60_000,
  })
  const closures = useMarketClosures()
  const view = report.data
  const symbols = view ? Object.keys(view.styles).sort() : []
  const blocker = view ? firstBlocker(view) : null
  const checks = view ? Object.entries(view.checks).sort((a, b) => b[1] - a[1]) : []
  return (
    <section aria-label="Why no trades" className="surface space-y-3 p-5">
      <SectionHeader
        icon="question"
        title="Why no trades?"
        subtitle="What held the autopilot back lately"
      />
      {report.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {report.error && <p className="text-sm text-rose-300">Could not load the report.</p>}
      {view && (
        <>
          <p className="text-sm text-slate-400">
            Last {view.hours} hours. AI spend today {formatUsd(view.aiSpentToday)} of{' '}
            {formatUsd(view.aiDollarsPerDay)}, counted from {aiDayStart()}.
          </p>
          {blocker && (
            <p className="rounded bg-amber-500/10 p-2 text-sm text-amber-200">
              Fix first: {blocker}
            </p>
          )}
          <div className="grid gap-3 md:grid-cols-2">
            {symbols.map((symbol) => (
              <div key={symbol}>
                <h3 className="font-medium">{headline(view, symbol)}</h3>
                {rightNow(latest.data ?? [], symbol, closures) && (
                  <p className="mt-1 rounded bg-sky-500/10 p-1.5 text-xs text-sky-200">
                    Right now: {rightNow(latest.data ?? [], symbol, closures)}
                  </p>
                )}
                <ul className="mt-1 space-y-0.5 text-sm text-slate-300">
                  {resultsOf(view, symbol)
                    .slice(0, TOP_REASONS)
                    .map((r) => (
                      <li key={r.label} className="flex justify-between gap-2">
                        <span>{r.label}</span>
                        <span className="tabular-nums text-slate-400">{r.count}</span>
                      </li>
                    ))}
                </ul>
              </div>
            ))}
          </div>
          {checks.length > 0 && (
            <div>
              <h3 className="font-medium">Safety checks on trade ideas</h3>
              <ul className="mt-1 space-y-0.5 text-sm text-slate-300">
                {checks.map(([code, count]) => (
                  <li key={code} className="flex justify-between gap-2">
                    <span>{CHECK_LABELS[code] ?? code}</span>
                    <span className="tabular-nums text-slate-400">{count}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </>
      )}
    </section>
  )
}
