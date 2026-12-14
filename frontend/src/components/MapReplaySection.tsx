import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { ApiError } from '../api/http'
import { runMapReplay } from '../api/reportsApi'
import type {
  MapReplayReport,
  ReplaySplit,
  ReplayStats,
  ReplayWindowSummary,
} from '../api/reportsTypes'
import { labelOf } from '../lib/opportunity'
import { formatR, rTone } from '../lib/whatIf'

/** Day ranges offered. */
const RANGES = [7, 14, 30] as const

/** Plain names for the two windows. */
const WINDOW_TITLES: Record<string, { title: string; note: string }> = {
  AS_LIVED: {
    title: 'As it happened',
    note: 'Each idea ends when it ended live (replaced, cancelled, expired or fired).',
  },
  TO_EXPIRY: {
    title: 'If ideas had been kept',
    note: 'Each idea stays armed until its own expiry, even if a newer read replaced it.',
  },
}

/**
 * Reports › Would the AI's plans have paid? (ADR-0063): replays every trade-map idea on
 * real-market 1-minute candles with the live entry rules, after fees. Runs on demand, because it
 * reads candles and takes a few seconds.
 */
export function MapReplaySection() {
  const [days, setDays] = useState<number>(7)
  const replay = useMutation({ mutationFn: (d: number) => runMapReplay(d) })
  const busy = replay.error instanceof ApiError && replay.error.status === 409
  return (
    <section
      aria-label="Would the AI's plans have paid"
      className="space-y-4 rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold">🧪 Would the AI's plans have paid?</h2>
          <p className="text-sm text-slate-400">
            Every idea on the AI's trade map, replayed minute by minute on real prices, after fees.
            1 R = the risk the idea planned.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <div role="tablist" aria-label="Replay days" className="flex rounded-lg bg-slate-950 p-1">
            {RANGES.map((d) => (
              <button
                key={d}
                role="tab"
                aria-selected={days === d}
                onClick={() => setDays(d)}
                className={`rounded-md px-3 py-1 text-sm ${
                  days === d ? 'bg-slate-700 text-white' : 'text-slate-400 hover:text-white'
                }`}
              >
                {d} days
              </button>
            ))}
          </div>
          <button
            onClick={() => replay.mutate(days)}
            disabled={replay.isPending}
            className="rounded-md bg-sky-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-sky-500 disabled:opacity-50"
          >
            {replay.isPending ? 'Replaying…' : 'Run replay'}
          </button>
        </div>
      </div>
      {replay.isPending && (
        <p className="text-sm text-slate-400">
          Fetching 1-minute candles and replaying. The first run can take a little longer.
        </p>
      )}
      {replay.error && (
        <p className="text-rose-300">
          {busy ? 'A replay is already running. Try again in a moment.' : 'The replay failed.'}
        </p>
      )}
      {replay.data && <ReplayBody report={replay.data} />}
      {!replay.data && !replay.isPending && !replay.error && (
        <p className="text-sm text-slate-500">Pick a range and press Run replay.</p>
      )}
    </section>
  )
}

/** Both windows side by side, then the splits. */
function ReplayBody({ report }: { report: MapReplayReport }) {
  return (
    <div className="space-y-4">
      <div className="grid gap-3 md:grid-cols-2">
        {report.windows.map((w) => (
          <WindowCard key={w.window} summary={w} />
        ))}
      </div>
      <p className="text-xs text-slate-500">
        “Take profit at TP1” closes everything at the first target. “Follow the plan” banks half at
        TP1, moves the stop to entry and lets the rest run to TP2 or TP3. Both close after{' '}
        {report.timeStopMinutes} min without reaching TP1 and after {report.maxHoldHours} h at most.
        When the stop and a target fall in the same minute the stop counts, so this leans cautious.
        An estimate for comparing rules, not a promise.
      </p>
      <div className="grid gap-4 md:grid-cols-2">
        <SplitTable title="By instrument (as it happened)" rows={report.bySymbol} />
        <SplitTable title="By AI conviction (as it happened)" rows={report.byConviction} />
        <SplitTable title="By setup (as it happened)" rows={report.bySetup} />
        <SplitTable title="If kept, by how the idea ended live" rows={report.byLiveEnd} />
      </div>
    </div>
  )
}

/** One window: what happened to the ideas and both exit rules. */
function WindowCard({ summary }: { summary: ReplayWindowSummary }) {
  const meta = WINDOW_TITLES[summary.window] ?? { title: summary.window, note: '' }
  return (
    <div className="space-y-2 rounded-lg border border-slate-800 bg-slate-950 p-3">
      <div>
        <h3 className="font-semibold">{meta.title}</h3>
        <p className="text-xs text-slate-500">{meta.note}</p>
      </div>
      <p className="text-sm text-slate-300">
        {summary.ideas} ideas: {summary.tp1Rule.trades} entered, {summary.notTriggered} never
        reached, {summary.stoppedFirst} stop hit first, {summary.chased} too late to chase
        {summary.stillOpen > 0 && `, ${summary.stillOpen} still open`}
        {summary.noData > 0 && `, ${summary.noData} without candles`}.
      </p>
      <StatsRow title="Take profit at TP1" stats={summary.tp1Rule} />
      <StatsRow title="Follow the plan" stats={summary.planRule} />
    </div>
  )
}

/** One exit rule's results. */
function StatsRow({ title, stats }: { title: string; stats: ReplayStats }) {
  return (
    <div className="flex flex-wrap items-baseline justify-between gap-x-3 border-t border-slate-800 pt-2 text-sm">
      <span className="text-slate-300">{title}</span>
      <span>
        <span className={rTone(stats.totalR)}>{formatR(stats.totalR)}</span>
        <span className="ml-2 text-xs text-slate-500">
          {stats.trades === 0
            ? 'no trades'
            : `${stats.winRatePct?.toFixed(0) ?? '–'}% won · ${formatR(stats.averageR)} each`}
          {stats.lowR !== null &&
            stats.highR !== null &&
            ` (likely ${formatR(stats.lowR)} to ${formatR(stats.highR)})`}
        </span>
      </span>
    </div>
  )
}

/** Plan-rule results for one grouping; hidden when empty. */
function SplitTable({ title, rows }: { title: string; rows: ReplaySplit[] }) {
  if (rows.length === 0) return null
  return (
    <div>
      <h3 className="mb-1 text-sm font-semibold text-slate-300">{title}</h3>
      <table className="w-full text-sm">
        <thead className="text-left text-xs text-slate-500">
          <tr>
            <th className="py-1 font-normal" />
            <th className="py-1 text-right font-normal">Ideas</th>
            <th className="py-1 text-right font-normal">Entered</th>
            <th className="py-1 text-right font-normal">Per trade</th>
            <th className="py-1 text-right font-normal">Total</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.key} className="border-t border-slate-800">
              <td className="py-1.5">{labelOf(r.key)}</td>
              <td className="py-1.5 text-right">{r.ideas}</td>
              <td className="py-1.5 text-right">{r.trades}</td>
              <td className={`py-1.5 text-right ${rTone(r.averageR)}`}>{formatR(r.averageR)}</td>
              <td className={`py-1.5 text-right ${rTone(r.totalR)}`}>{formatR(r.totalR)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
