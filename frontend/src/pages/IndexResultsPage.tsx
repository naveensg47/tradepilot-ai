import { useState } from 'react'
import type { IndexTrade } from '../api/indexesTypes'
import { LoadError } from '../components/indexes/Notice'
import { ResultCurve } from '../components/ResultCurve'
import { WorkspaceTitle } from '../components/Workspace'
import { daysAgo, useIndexSummary, useIndexTrades } from '../hooks/useIndexes'
import { INDEX_MARKETS, indiaDay, rupees, signedRupees, tally, tradingDay } from '../lib/indexes'
import { moneyTone } from '../lib/money'
import { TRADE_TYPE_LABELS } from '../lib/tradeTypes'

/** Periods to choose from; days back from today, or everything. */
const PERIODS = [
  { label: '7 days', days: 7 },
  { label: '30 days', days: 30 },
  { label: 'All', days: null },
] as const

/** Fewer ended trades than this say little about a rule. */
const ENOUGH = 30
/** No trade runs longer than this. */
const LONGEST_DAYS = 45

/**
 * Results of the Zerodha account (/zerodha/results, ADR-0196, ADR-0199): every ended paper trade in
 * rupees after charges, in total, per rule, per index and per day.
 */
export function IndexResultsPage() {
  const [days, setDays] = useState<number | null>(30)
  // Trades are asked for by the day they opened, and one that ended in the period may be older.
  const trades = useIndexTrades(days == null ? {} : { from: daysAgo(days + LONGEST_DAYS) })
  const since = days == null ? '' : daysAgo(days - 1)
  return (
    <div className="max-w-5xl space-y-5">
      <WorkspaceTitle area="Zerodha" title="Paper results">
        <div role="group" aria-label="Period" className="segments">
          {PERIODS.map((p) => (
            <button
              key={p.label}
              type="button"
              aria-pressed={p.days === days}
              onClick={() => setDays(p.days)}
            >
              {p.label}
            </button>
          ))}
        </div>
      </WorkspaceTitle>
      {trades.isPending && <p className="text-slate-400">Loading…</p>}
      {trades.isError && !trades.data && <LoadError what="the results" />}
      {trades.data && <Results trades={trades.data} since={since} />}
    </div>
  )
}

/** Everything for the trades that ended on or after a day. */
function Results({ trades, since }: { trades: IndexTrade[]; since: string }) {
  const summary = useIndexSummary()
  const ended = trades
    .filter((t) => t.state === 'CLOSED' && t.closedAt && t.netRupees != null)
    .filter((t) => dayOf(t) >= since)
    .sort((a, b) => Date.parse(a.closedAt ?? '') - Date.parse(b.closedAt ?? ''))
  const all = tally(ended)
  if (all.trades === 0) {
    return (
      <p className="surface p-5 text-sm text-slate-400">
        No paper trade ended in this period. The results fill in as trades end.
      </p>
    )
  }
  const points = ended.map((t, i) => ({
    at: t.closedAt ?? '',
    // Trades are numbered within the period; their own ids are not for reading.
    tradeId: i + 1,
    cumulativePnl: ended.slice(0, i + 1).reduce((sum, e) => sum + (e.netRupees ?? 0), 0),
  }))
  const daysTraded = [...new Set(ended.map(dayOf))].reverse()
  return (
    <>
      <dl className="surface metric-strip grid grid-cols-2 gap-y-4 lg:grid-cols-4">
        <Metric
          label="Result after charges"
          value={signedRupees(all.netRupees)}
          tone={moneyTone(all.netRupees)}
        />
        <Metric label="Won" value={`${Math.round((100 * all.won) / all.trades)}%`} />
        <Metric label="Trades" value={String(all.trades)} />
        <Metric label="Charges paid" value={rupees(all.chargesRupees)} />
      </dl>
      {all.trades < ENOUGH && (
        <p className="text-sm text-slate-400">
          Only {all.trades} trade{all.trades === 1 ? '' : 's'} so far. Judge a rule after {ENOUGH}{' '}
          or more.
        </p>
      )}
      {points.length > 1 && (
        <ResultCurve points={points} up={all.netRupees >= 0} format={signedRupees} />
      )}
      {summary.isError && !summary.data && <LoadError what="the rules" />}
      <Table
        title="By rule"
        rows={(summary.data?.types ?? []).map((rule) => ({
          name: `${TRADE_TYPE_LABELS[rule.type]}: ${rule.strategy ?? 'no rule'}`,
          trades: ended.filter((t) => t.type === rule.type && t.strategy === rule.strategy),
          note: rule.pastTest,
        }))}
      />
      <Table
        title="By index"
        rows={INDEX_MARKETS.map((m) => ({
          name: m.name,
          trades: ended.filter((t) => t.market === m.key),
        }))}
      />
      <Table
        title="By day"
        rows={daysTraded.map((day) => ({
          name: tradingDay(day),
          trades: ended.filter((t) => dayOf(t) === day),
        }))}
      />
    </>
  )
}

/** India's day on which a trade ended. */
function dayOf(t: IndexTrade): string {
  return indiaDay(Date.parse(t.closedAt ?? ''))
}

/** Trades, won, charges and result for each row. */
function Table({
  title,
  rows,
}: {
  title: string
  rows: { name: string; trades: IndexTrade[]; note?: string }[]
}) {
  return (
    <section aria-label={title} className="surface overflow-x-auto p-4">
      <h2 className="card-title mb-2">{title}</h2>
      <table className="w-full text-sm tabular-nums">
        <thead className="text-xs text-slate-400">
          <tr>
            <th className="py-1 text-left font-normal">
              <span className="sr-only">Name</span>
            </th>
            <th className="py-1 text-right font-normal">Trades</th>
            <th className="py-1 text-right font-normal">Won</th>
            <th className="py-1 text-right font-normal">Charges</th>
            <th className="py-1 text-right font-normal">Result</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => {
            const sum = tally(row.trades)
            return (
              <tr key={row.name} className="border-t border-slate-800 align-top">
                <td className="py-2 pr-3">
                  {row.name}
                  {row.note && (
                    <span className="block max-w-md text-xs text-slate-400">{row.note}</span>
                  )}
                </td>
                <td className="py-2 text-right">{sum.trades}</td>
                <td className="py-2 pl-3 text-right">{sum.trades ? sum.won : '–'}</td>
                <td className="py-2 pl-3 text-right">
                  {sum.trades ? rupees(sum.chargesRupees) : '–'}
                </td>
                <td
                  className={`py-2 pl-3 text-right font-semibold whitespace-nowrap ${moneyTone(sum.netRupees)}`}
                >
                  {sum.trades ? signedRupees(sum.netRupees) : '–'}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </section>
  )
}

/** One big number. */
function Metric({ label, value, tone = '' }: { label: string; value: string; tone?: string }) {
  return (
    <div className="metric">
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className={`mt-1 text-2xl font-semibold tabular-nums ${tone}`}>{value}</dd>
    </div>
  )
}
