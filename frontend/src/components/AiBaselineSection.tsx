import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchAiBaseline } from '../api/reportsApi'
import type { BaselineComparison } from '../api/reportsTypes'
import { scoreLine, seconds, signedR } from '../lib/aiBaseline'

/** Look-back choices, in days. */
const DAYS = [7, 14, 30] as const

/**
 * Reports › AI against the chart reader (R16, ADR-0087): on the same candle closes, what the AI
 * decided next to the setup the code's own chart reader saw, both scored, how often they agreed,
 * and how long the AI took. Hindsight on stored candles: a measure, not a promise.
 */
export function AiBaselineSection() {
  const [days, setDays] = useState<number>(7)
  const report = useQuery({
    queryKey: ['reports', 'ai-baseline', days],
    queryFn: () => fetchAiBaseline(days),
  })
  return (
    <section
      aria-label="AI against the chart reader"
      className="space-y-4 rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold">🧪 AI against the chart reader</h2>
          <p className="text-sm text-slate-400">
            Does the AI do better than the code reading the chart by itself on the same closes?
          </p>
        </div>
        <div role="group" aria-label="Look back" className="flex gap-1 text-sm">
          {DAYS.map((d) => (
            <button
              key={d}
              type="button"
              aria-pressed={d === days}
              onClick={() => setDays(d)}
              className={`rounded-md px-2.5 py-1 ${d === days ? 'bg-sky-500/20 text-sky-200' : 'text-slate-400 hover:bg-slate-800'}`}
            >
              {d} days
            </button>
          ))}
        </div>
      </div>
      {report.isPending && <p className="text-slate-400">Loading…</p>}
      {report.error && <p className="text-rose-300">Could not load the comparison.</p>}
      {report.data && <Body report={report.data} />}
    </section>
  )
}

/** The figures. */
function Body({ report }: { report: BaselineComparison }) {
  if (report.closesAsked === 0) {
    return (
      <p className="text-sm text-slate-400">
        The AI answered no candle close in this period
        {report.aiUnavailable > 0 && ` (${report.aiUnavailable} times it gave no usable answer)`}.
      </p>
    )
  }
  const a = report.agreement
  return (
    <div className="space-y-4 text-sm">
      <dl className="grid gap-3 sm:grid-cols-2">
        <Side title="The AI's own entries" r={signedR(report.ai)} line={scoreLine(report.ai)} />
        <Side
          title="The chart reader alone"
          r={signedR(report.code)}
          line={scoreLine(report.code)}
        />
      </dl>
      <p className="text-slate-300">
        Of {report.closesAsked} closes the AI answered: entered {report.stances.ENTER ?? 0}, waited
        with a plan {report.stances.WAIT ?? 0}, passed {report.stances.REJECT ?? 0}.
        {report.aiUnavailable > 0 &&
          ` ${report.aiUnavailable} more had no usable AI answer (a technical failure, not a pass).`}
      </p>
      <ul className="grid gap-1 text-slate-400 sm:grid-cols-2">
        <li>Both saw a trade the same way: {a.bothSameSide}</li>
        <li>They disagreed on the side: {a.oppositeSides}</li>
        <li>Only the AI saw a trade: {a.aiOnly}</li>
        <li>Only the reader saw one, the AI waited: {a.codeOnlyAiWaited}</li>
        <li>Only the reader saw one, the AI passed: {a.codeOnlyAiRejected}</li>
        <li>Neither saw a trade: {a.neither}</li>
      </ul>
      {report.latency.calls > 0 && (
        <p className="text-slate-400">
          AI answer time: usually {seconds(report.latency.medianMillis)}, 9 in 10 within{' '}
          {seconds(report.latency.p90Millis)}, slowest {seconds(report.latency.maxMillis)}.
        </p>
      )}
      <p className="text-xs text-slate-500">
        Prompts used:{' '}
        {Object.entries(report.promptVersions)
          .map(([v, n]) => `${v} (${n})`)
          .join(', ') || 'none recorded'}
        .{report.truncated && ' Very busy period: only the first part was read.'}
      </p>
      <details className="text-xs text-slate-500">
        <summary className="cursor-pointer">How this is scored</summary>
        <p className="mt-1">{report.assumptions}</p>
      </details>
    </div>
  )
}

/** One side's total. */
function Side({ title, r, line }: { title: string; r: string; line: string }) {
  return (
    <div className="rounded-lg bg-slate-950/40 p-3">
      <dt className="text-xs text-slate-400">{title}</dt>
      <dd className="text-2xl font-semibold tabular-nums">{r}</dd>
      <dd className="text-xs text-slate-500">{line}</dd>
    </div>
  )
}
