import { WorkspaceTitle, DeskLink } from '../components/Workspace'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { fetchBacktest, fetchBacktests, fetchLiveStrategy, runBacktest } from '../api/backtestApi'
import type { BacktestDetail, BacktestSource, BacktestSummary } from '../api/backtestTypes'
import { ApiError } from '../api/http'
import { fetchTradingStyles } from '../api/signalsApi'
import type { TradingStyle, TradingStyles } from '../api/signalsTypes'
import { EquityChart } from '../components/EquityChart'
import {
  BACKTEST_EXIT_LABELS,
  dollarsPlain,
  EMPTY_WHAT_IF,
  exitRows,
  feeWarning,
  liveHints,
  percent,
  ruleRows,
  runTitle,
  signedDollars,
  signedR,
  skippedRows,
  SOURCE_HINTS,
  SOURCE_LABELS,
  toOverrides,
  verdict,
  type WhatIfFields,
} from '../lib/backtest'
import { assetName } from '../lib/decisions'
import { formatClock } from '../lib/discipline'
import { STYLE_LABELS, STYLES, TIMEFRAME_LABELS } from '../lib/signals'
import { AiTestTab } from './AiTestTab'
import { StrategyComparison } from './StrategyComparison'
import { StrategyFinder } from './StrategyFinder'

/** Query key of the past runs. */
const RUNS_KEY = ['backtests'] as const

/** Periods offered, in days. */
const PERIODS = [30, 60, 90] as const

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown, fallback: string): string {
  if (error instanceof ApiError && error.detail) {
    return error.detail
  }
  return error instanceof Error && !(error instanceof ApiError) ? error.message : fallback
}

/** The page's research tabs. */
type Tab = 'find' | 'test' | 'compare' | 'ai'

/**
 * Strategies & Backtest (/strategies). "Choose strategies" (ADR-0030, ADR-0136) holds one scalp,
 * one intraday and one swing strategy per market, picked from a search of one to two years of
 * prices. "Test my rules" (Phase 3a, ADR-0027) replays past prices through the
 * autopilot's own rules with fees and "what if" changes. "Test the AI" (ADR-0137) asks the AI about
 * past moments and compares it with guessing; only this one costs money, shown before it starts.
 * None of them changes a live setting on its own.
 */
export function StrategiesPage() {
  const [tab, setTab] = useState<Tab>('find')
  const tabClass = (t: Tab) =>
    `rounded-md px-3 py-1.5 text-sm font-medium ${
      tab === t ? 'bg-slate-700 text-white' : 'text-slate-400 hover:text-slate-200'
    }`
  return (
    <div className="space-y-6">
      <div>
        <WorkspaceTitle title="Strategies &amp; Backtest" area="Research">
          <DeskLink to="/review/lab">Strategy lab</DeskLink>
          <DeskLink to="/reports">Performance</DeskLink>
        </WorkspaceTitle>
        <p className="mt-1 max-w-3xl text-sm text-slate-300">
          Choose the strategies the autopilot may trade beside the AI, or replay your own rules on
          past prices. Tests include Delta&apos;s fees. Only &quot;Test the AI&quot; uses the AI and
          costs money.
        </p>
      </div>
      <div role="tablist" className="strategy-modes">
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'find'}
          onClick={() => setTab('find')}
          className={tabClass('find')}
        >
          Choose strategies<small aria-hidden>Scalp, intraday and swing</small>
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'test'}
          onClick={() => setTab('test')}
          className={tabClass('test')}
        >
          Test my rules<small aria-hidden>Replay a custom setup</small>
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'compare'}
          onClick={() => setTab('compare')}
          className={tabClass('compare')}
        >
          Compare strategies<small aria-hidden>Review differences</small>
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'ai'}
          onClick={() => setTab('ai')}
          className={tabClass('ai')}
        >
          Test the AI<small aria-hidden>Does it beat guessing?</small>
        </button>
      </div>
      {tab === 'find' ? (
        <StrategyFinder />
      ) : tab === 'compare' ? (
        <StrategyComparison />
      ) : tab === 'ai' ? (
        <AiTestTab />
      ) : (
        <BacktestTab />
      )}
    </div>
  )
}

/** Test my rules: the Phase 3a backtest form, past runs and results. */
function BacktestTab() {
  const queryClient = useQueryClient()
  const styles = useQuery({ queryKey: ['signals', 'styles'], queryFn: fetchTradingStyles })
  const runs = useQuery({ queryKey: RUNS_KEY, queryFn: () => fetchBacktests() })
  const [openId, setOpenId] = useState<number | null>(null)
  const [latest, setLatest] = useState<BacktestDetail | null>(null)
  const opened = useQuery({
    queryKey: ['backtests', openId],
    queryFn: () => fetchBacktest(openId as number),
    enabled: openId != null && latest?.summary.id !== openId,
  })
  const shown = latest && latest.summary.id === openId ? latest : (opened.data ?? null)

  const onRan = (detail: BacktestDetail) => {
    setLatest(detail)
    setOpenId(detail.summary.id)
    void queryClient.invalidateQueries({ queryKey: RUNS_KEY, exact: true })
  }

  return (
    <div className="space-y-6">
      <div className="grid gap-6 lg:grid-cols-[18rem_1fr]">
        <PastRuns
          runs={runs.data}
          loading={runs.isPending}
          failed={runs.isError}
          openId={openId}
          onOpen={setOpenId}
        />
        <div className="min-w-0 space-y-6">
          {styles.data ? (
            <RunForm styles={styles.data} onRan={onRan} />
          ) : (
            <p className="text-slate-400">
              {styles.isError ? 'Could not load the instruments.' : 'Loading…'}
            </p>
          )}
          {openId != null && !shown && opened.isPending && (
            <p className="text-slate-400">Loading the run…</p>
          )}
          {shown && <Results detail={shown} />}
        </div>
      </div>
    </div>
  )
}

/** The list of past runs; a click opens one. */
function PastRuns({
  runs,
  loading,
  failed,
  openId,
  onOpen,
}: {
  runs: BacktestSummary[] | undefined
  loading: boolean
  failed: boolean
  openId: number | null
  onOpen: (id: number) => void
}) {
  return (
    <section aria-label="Past runs" className="space-y-2">
      <h2 className="text-lg font-semibold">Past runs</h2>
      {loading && <p className="text-sm text-slate-400">Loading…</p>}
      {failed && <p className="text-sm text-rose-300">Could not load past runs.</p>}
      {runs && runs.length === 0 && (
        <p className="text-sm text-slate-400">No runs yet. Your first one appears here.</p>
      )}
      <ul className="space-y-2">
        {runs?.map((r) => (
          <li key={r.id}>
            <button
              type="button"
              onClick={() => onOpen(r.id)}
              aria-current={r.id === openId}
              className={`w-full rounded-lg border p-3 text-left ${
                r.id === openId
                  ? 'border-sky-500/60 bg-sky-500/10'
                  : 'border-slate-800 bg-slate-900/60 hover:border-slate-600'
              }`}
            >
              <span className="block text-sm font-medium text-slate-100">{runTitle(r)}</span>
              <span className="block text-xs text-slate-400">
                {SOURCE_LABELS[r.source]}
                {r.overrides ? ' · what if' : ''} · {formatClock(r.createdAt)}
              </span>
              <span
                className={`mt-1 block text-sm font-semibold ${
                  r.metrics.netPnl >= 0 ? 'text-emerald-300' : 'text-rose-300'
                }`}
              >
                {r.metrics.trades === 0
                  ? 'No trades'
                  : `${signedDollars(r.metrics.netPnl)} · ${r.metrics.trades} trades · ${signedR(r.metrics.averageR)} each`}
              </span>
            </button>
          </li>
        ))}
      </ul>
    </section>
  )
}

/** The backtest form: instrument, trading style, period, idea source, balance and "what if". */
function RunForm({
  styles,
  onRan,
}: {
  styles: TradingStyles
  onRan: (detail: BacktestDetail) => void
}) {
  const first = styles.instruments[0]
  const [symbol, setSymbol] = useState(first?.symbol ?? '')
  const [style, setStyle] = useState<TradingStyle>(first?.style ?? 'SCALP')
  const live = useQuery({
    queryKey: ['backtests', 'live-strategy', symbol, style],
    queryFn: () => fetchLiveStrategy(symbol, style),
    enabled: symbol !== '',
  }).data
  const [days, setDays] = useState<number>(90)
  const [source, setSource] = useState<BacktestSource>('CODE_RULES')
  const [balance, setBalance] = useState('')
  const [whatIf, setWhatIf] = useState<WhatIfFields>(EMPTY_WHAT_IF)
  const run = useMutation({
    mutationFn: () =>
      runBacktest({
        symbol,
        style,
        days,
        source,
        startingEquity: balance.trim() === '' ? undefined : Number(balance),
        overrides: toOverrides(whatIf),
      }),
    onSuccess: onRan,
  })
  const chooseSymbol = (next: string) => {
    setSymbol(next)
    const row = styles.instruments.find((r) => r.symbol === next)
    if (row) {
      setStyle(row.style)
    }
  }
  const submit = (event: FormEvent) => {
    event.preventDefault()
    run.mutate()
  }
  const hints = live ? liveHints(live) : EMPTY_WHAT_IF
  const field = (key: keyof WhatIfFields, label: string, unit: string) => (
    <label className="text-sm text-slate-300">
      {label}
      <span className="mt-1 flex items-center gap-1">
        <input
          inputMode="decimal"
          value={whatIf[key]}
          placeholder={hints[key]}
          onChange={(e) => setWhatIf({ ...whatIf, [key]: e.target.value })}
          className="w-24 rounded-md border border-slate-700 bg-slate-900 px-2 py-1 text-slate-100"
        />
        <span className="text-xs text-slate-500">{unit}</span>
      </span>
    </label>
  )
  const select = 'mt-1 block rounded-md border border-slate-700 bg-slate-900 px-2 py-1'

  return (
    <form onSubmit={submit} aria-label="Run a backtest" className="space-y-4 surface p-4">
      <div className="flex flex-wrap items-end gap-4">
        <label className="text-sm text-slate-300">
          Instrument
          <select value={symbol} onChange={(e) => chooseSymbol(e.target.value)} className={select}>
            {styles.instruments.map((r) => (
              <option key={r.symbol} value={r.symbol}>
                {assetName(r.symbol)}
              </option>
            ))}
          </select>
        </label>
        <label className="text-sm text-slate-300">
          Style
          <select
            value={style}
            onChange={(e) => setStyle(e.target.value as TradingStyle)}
            className={select}
          >
            {STYLES.map((st) => {
              const option = styles.styles.find((o) => o.name === st)
              return (
                <option key={st} value={st}>
                  {STYLE_LABELS[st]}
                  {option ? ` (${TIMEFRAME_LABELS[option.timeframe]} candles)` : ''}
                </option>
              )
            })}
          </select>
        </label>
        <label className="text-sm text-slate-300">
          Period
          <select value={days} onChange={(e) => setDays(Number(e.target.value))} className={select}>
            {PERIODS.map((d) => (
              <option key={d} value={d}>
                Last {d} days
              </option>
            ))}
          </select>
        </label>
        <label className="text-sm text-slate-300">
          Starting balance
          <span className="mt-1 flex items-center gap-1">
            <span className="text-slate-500">$</span>
            <input
              inputMode="decimal"
              value={balance}
              placeholder="10000"
              onChange={(e) => setBalance(e.target.value)}
              className="w-28 rounded-md border border-slate-700 bg-slate-900 px-2 py-1 text-slate-100"
            />
          </span>
        </label>
      </div>
      <fieldset className="space-y-2">
        <legend className="text-sm text-slate-300">Trade ideas</legend>
        <div className="grid gap-2 sm:grid-cols-2">
          {(Object.keys(SOURCE_LABELS) as BacktestSource[]).map((s) => (
            <label
              key={s}
              className={`cursor-pointer rounded-lg border p-3 ${
                source === s ? 'border-sky-500/60 bg-sky-500/10' : 'border-slate-700'
              }`}
            >
              <input
                type="radio"
                name="source"
                value={s}
                checked={source === s}
                onChange={() => setSource(s)}
                className="mr-2"
              />
              <span className="text-sm font-medium text-slate-100">{SOURCE_LABELS[s]}</span>
              <span className="mt-1 block text-xs text-slate-400">{SOURCE_HINTS[s]}</span>
            </label>
          ))}
        </div>
      </fieldset>
      <details className="rounded-lg border border-slate-800 p-3">
        <summary className="cursor-pointer text-sm text-slate-200">
          What if… (optional: try other rules; empty fields keep your live settings)
        </summary>
        <div className="mt-3 flex flex-wrap gap-4">
          {field('riskPct', 'Risk per trade', '% of balance')}
          {field('partialPct', 'Taken off at target 1', '%')}
          {field('trailAtrMultiple', 'Trailing stop distance', '× average range')}
          {field('timeStopBars', 'Candles to reach target 1', 'candles')}
          {field('maxTradesPerDay', 'Trades per day', 'trades')}
          {field('dailyLossPct', 'Daily loss limit', '% of balance')}
        </div>
      </details>
      <div className="flex items-center gap-3">
        <button
          type="submit"
          disabled={run.isPending || symbol === ''}
          className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {run.isPending ? 'Running…' : 'Run backtest'}
        </button>
        {run.error && (
          <p role="alert" className="text-sm text-rose-300">
            {errorText(run.error, 'The backtest could not run.')}
          </p>
        )}
      </div>
    </form>
  )
}

/** One stat tile. */
function Tile({
  label,
  value,
  hint,
  tone,
}: {
  label: string
  value: string
  hint: string
  tone?: string
}) {
  return (
    <div className="surface p-4">
      <div className="text-xs text-slate-400">{label}</div>
      <div className={`mt-1 text-2xl font-bold ${tone ?? 'text-slate-100'}`}>{value}</div>
      <div className="mt-1 text-xs text-slate-500">{hint}</div>
    </div>
  )
}

/** A run's result: verdict, tiles, balance curve, how trades ended, skipped ideas, trades, rules. */
function Results({ detail }: { detail: BacktestDetail }) {
  const { summary, result, strategy } = detail
  const m = result.metrics
  const fees = feeWarning(m)
  const skipped = skippedRows(result)
  const exits = exitRows(m)
  const good = m.netPnl >= 0
  return (
    <section aria-label="Backtest result" className="space-y-4">
      <div>
        <h2 className="text-lg font-semibold">{runTitle(summary)}</h2>
        <p className="text-xs text-slate-400">
          {SOURCE_LABELS[summary.source]}
          {summary.overrides ? ' · with what-if changes' : ' · your live settings'} · ran in{' '}
          {summary.durationMs} ms
        </p>
      </div>
      <p className={`text-base font-medium ${good ? 'text-emerald-200' : 'text-rose-200'}`}>
        {verdict(m)}
      </p>
      {fees && (
        <p
          role="note"
          className="rounded-md border border-amber-500/30 bg-amber-500/10 p-3 text-sm text-amber-100"
        >
          {fees}
        </p>
      )}
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <Tile
          label="Average per trade"
          value={signedR(m.averageR)}
          hint="After fees. 1R is what one trade risks."
          tone={m.averageR != null && m.averageR < 0 ? 'text-rose-300' : 'text-emerald-300'}
        />
        <Tile
          label="Win rate"
          value={percent(m.winRatePct)}
          hint={`${m.wins} won, ${m.losses} lost`}
        />
        <Tile
          label="Worst drop"
          value={m.maxDrawdownPct > 0 ? `-${percent(m.maxDrawdownPct)}` : '0%'}
          hint="Largest fall of the balance from a high"
        />
        <Tile
          label="Trades"
          value={String(m.trades)}
          hint={`${result.ideas} ideas, ${result.notFilled} entries never filled`}
        />
      </div>
      {result.equityCurve.length > 1 && (
        <div className="surface p-4">
          <div className="mb-2 text-xs text-slate-400">
            Balance after each trade: {dollarsPlain(m.startingEquity)} →{' '}
            {dollarsPlain(m.endingEquity)}
          </div>
          <EquityChart points={result.equityCurve} />
        </div>
      )}
      <div className="grid gap-4 md:grid-cols-2">
        <CountList title="How trades ended" rows={exits} empty="No trades." />
        <CountList title="Ideas not taken, and why" rows={skipped} empty="Every idea was taken." />
      </div>
      {result.trades.length > 0 && (
        <details className="rounded-xl border border-slate-800 p-3">
          <summary className="cursor-pointer text-sm text-slate-200">
            Every trade ({result.trades.length})
          </summary>
          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="text-xs text-slate-400">
                <tr>
                  <th className="py-1 pr-3">Opened</th>
                  <th className="py-1 pr-3">Side</th>
                  <th className="py-1 pr-3">Entry</th>
                  <th className="py-1 pr-3">Exit</th>
                  <th className="py-1 pr-3">How it ended</th>
                  <th className="py-1 pr-3 text-right">Result</th>
                </tr>
              </thead>
              <tbody>
                {[...result.trades].reverse().map((t) => (
                  <tr key={t.openedAt} className="border-t border-slate-800">
                    <td className="py-1 pr-3 text-slate-300">{formatClock(t.openedAt)}</td>
                    <td className="py-1 pr-3">{t.direction === 'LONG' ? 'Buy' : 'Sell'}</td>
                    <td className="py-1 pr-3">{t.entry}</td>
                    <td className="py-1 pr-3">{t.exitPrice}</td>
                    <td className="py-1 pr-3 text-slate-300">
                      {BACKTEST_EXIT_LABELS[t.exitReason]}
                    </td>
                    <td
                      className={`py-1 pr-3 text-right ${t.pnl >= 0 ? 'text-emerald-300' : 'text-rose-300'}`}
                    >
                      {signedDollars(t.pnl)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </details>
      )}
      {strategy && (
        <details className="rounded-xl border border-slate-800 p-3">
          <summary className="cursor-pointer text-sm text-slate-200">
            Rules used (version {strategy.fingerprint.slice(0, 8)})
          </summary>
          <dl className="mt-3 grid gap-x-6 gap-y-1 text-sm sm:grid-cols-2">
            {ruleRows(strategy.config).map((r) => (
              <div
                key={r.label}
                className="flex justify-between gap-3 border-b border-slate-800 py-1"
              >
                <dt className="text-slate-400">{r.label}</dt>
                <dd className="text-slate-100">{r.value}</dd>
              </div>
            ))}
          </dl>
        </details>
      )}
    </section>
  )
}

/** A titled list of labels with counts. */
function CountList({
  title,
  rows,
  empty,
}: {
  title: string
  rows: { label: string; count: number }[]
  empty: string
}) {
  return (
    <div className="surface p-4">
      <h3 className="mb-2 text-sm font-semibold text-slate-200">{title}</h3>
      {rows.length === 0 ? (
        <p className="text-sm text-slate-400">{empty}</p>
      ) : (
        <ul className="space-y-1 text-sm">
          {rows.map((r) => (
            <li key={r.label} className="flex justify-between gap-3">
              <span className="text-slate-300">{r.label}</span>
              <span className="text-slate-100">{r.count}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
