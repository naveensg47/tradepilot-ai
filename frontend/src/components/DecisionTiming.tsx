import type { DecisionSummary } from '../api/insightsTypes'
import { durationText, summarizeTiming, readDelays } from '../lib/decisionTiming'

export function DecisionTiming({
  rows,
  slowest,
  onSort,
}: {
  rows: DecisionSummary[]
  slowest: boolean
  onSort: (value: boolean) => void
}) {
  const { count, median, p95, skipped } = summarizeTiming(rows)
  const delays = readDelays(rows)
  const unavailable = rows.filter((d) => d.skipReason === 'AI_UNAVAILABLE')
  const blocked = unavailable.filter((d) => d.headline?.startsWith('AI_REQUEST_BLOCKED:')).length
  const rejected = unavailable.filter((d) =>
    d.headline?.startsWith('AI_ERROR: Claude API error 400'),
  ).length
  if (!count && !slowest && unavailable.length === 0)
    return (
      <p className="text-xs text-slate-400">
        No usable AI call timings in these {rows.length} decisions.
      </p>
    )
  return (
    <section
      aria-label="AI call timing"
      className="rounded-lg border border-slate-800 bg-slate-900 p-3 text-xs text-slate-300 tabular-nums"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-medium text-slate-100">AI call timing</h2>
        <button
          type="button"
          aria-pressed={slowest}
          onClick={() => onSort(!slowest)}
          className="rounded border border-slate-700 px-2 py-1 hover:bg-slate-800 aria-pressed:border-cyan-600 aria-pressed:text-cyan-200"
        >
          Slowest first
        </button>
      </div>
      <dl className="my-3 grid grid-cols-3 divide-x divide-slate-700 text-center">
        {(
          [
            ['Timed', count + '/' + rows.length],
            ['Median', median == null ? '—' : durationText(median)],
            ['P95', p95 == null ? '—' : durationText(p95)],
          ] as const
        ).map(([label, value]) => (
          <div key={label}>
            <dt className="text-slate-400">{label}</dt>
            <dd className="mt-1 font-mono text-sm text-white">{value}</dd>
          </div>
        ))}
      </dl>
      {count > 0 && (
        <>
          <div aria-hidden="true" className="flex h-1.5 overflow-hidden rounded-full bg-slate-600">
            <span
              className="bg-cyan-400"
              style={{ width: (100 * (count - skipped)) / count + '%' }}
            />
          </div>
          <p className="mt-1">
            <span className="text-cyan-300">{count - skipped} signals</span> · {skipped} skips with
            recorded timing
          </p>
        </>
      )}
      {unavailable.length > 0 && (
        <p className="mt-2 text-amber-200">
          AI unavailable on {unavailable.length} loaded decisions
          {rejected > 0 ? ' · ' + rejected + ' requests rejected (HTTP 400)' : ''}
          {blocked > 0 ? ' · ' + blocked + ' blocked locally' : ''}. These skips do not represent
          market judgments.
        </p>
      )}
      {delays.timed > 0 && (
        <details className="mt-3">
          <summary className="cursor-pointer text-cyan-200">
            Repeated skips and late decisions · 5m
          </summary>
          <p className="my-2">
            {delays.nextBar} of {delays.timed} timed decisions arrived at least one candle after
            close.
          </p>
          {delays.repeats.length === 0 ? (
            <p>No adjacent timed repeats outside AI unavailability.</p>
          ) : (
            delays.repeats.map(([label, r]) => (
              <p key={label}>
                {label} · {r.count} repeated · {durationText(r.ms)}
              </p>
            ))
          )}
          <p className="mt-2 text-slate-400">
            Excludes AI unavailable. Same skip reason and recorded regime on adjacent closes.
            Durations count follow-up calls only. Market changes can justify another read. Includes
            all loaded rows before local filters.
          </p>
        </details>
      )}
      <details className="mt-2 text-slate-400">
        <summary className="cursor-pointer">How to read this sample</summary>
        <p className="mt-1 leading-5">
          Latest matching decisions, up to 200. Only positive recorded durations count. P95 needs 20
          samples. Timing covers the recorded AI call and may omit earlier attempts. It excludes
          order execution. Missing timing cannot tell us whether the AI was called.
        </p>
      </details>
    </section>
  )
}
