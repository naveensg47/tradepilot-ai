import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchCloseTrace } from '../api/reportsApi'
import type { CloseTrace } from '../api/reportsTypes'
import { STAGE_LABELS, closeTime, pathReason, stageCounts, stageTone } from '../lib/closeTrace'
import { formatSeconds, labelOf } from '../lib/opportunity'

/** Look-back choices, in hours. */
const HOURS = [6, 24, 72] as const

/** Instrument choices; null is all. */
const INSTRUMENTS: { value: string | null; label: string }[] = [
  { value: null, label: 'All' },
  { value: 'XAUTUSD', label: 'Gold' },
  { value: 'BTCUSD', label: 'Bitcoin' },
]

/**
 * Reports › Every close, traced (R11, ADR-0082): for each recent candle close, what the read
 * did and where each idea it armed ended, with the reason and how long it took.
 */
export function CloseTraceSection() {
  const [hours, setHours] = useState<number>(24)
  const [symbol, setSymbol] = useState<string | null>(null)
  const trace = useQuery({
    queryKey: ['reports', 'close-trace', hours, symbol],
    queryFn: () => fetchCloseTrace(hours, symbol),
    refetchInterval: 60_000,
  })
  return (
    <section
      aria-label="Every close, traced"
      className="space-y-4 rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold">🔎 Every close, traced</h2>
          <p className="text-sm text-slate-400">
            Why each candle close did or did not become a trade, and how long each step took.
          </p>
        </div>
        <div className="flex flex-wrap gap-2 text-sm">
          <Choice
            label="Instrument"
            options={INSTRUMENTS.map((i) => ({ key: i.value ?? 'ALL', label: i.label }))}
            value={symbol ?? 'ALL'}
            onChange={(key) => setSymbol(key === 'ALL' ? null : key)}
          />
          <Choice
            label="Look back"
            options={HOURS.map((h) => ({ key: String(h), label: `${h} h` }))}
            value={String(hours)}
            onChange={(key) => setHours(Number(key))}
          />
        </div>
      </div>
      {trace.isPending && <p className="text-slate-400">Loading…</p>}
      {trace.error && <p className="text-rose-300">Could not load the close trace.</p>}
      {trace.data && <TraceBody traces={trace.data} />}
    </section>
  )
}

/** A small button group. */
function Choice({
  label,
  options,
  value,
  onChange,
}: {
  label: string
  options: { key: string; label: string }[]
  value: string
  onChange: (key: string) => void
}) {
  return (
    <div
      role="group"
      aria-label={label}
      className="flex overflow-hidden rounded border border-slate-700"
    >
      {options.map((o) => (
        <button
          key={o.key}
          type="button"
          aria-pressed={o.key === value}
          onClick={() => onChange(o.key)}
          className={`px-2 py-1 ${o.key === value ? 'bg-slate-700 text-white' : 'text-slate-400 hover:bg-slate-800'}`}
        >
          {o.label}
        </button>
      ))}
    </div>
  )
}

/** The stage totals and one row per close. */
function TraceBody({ traces }: { traces: CloseTrace[] }) {
  if (traces.length === 0) {
    return <p className="text-sm text-slate-400">No candle closes in this time.</p>
  }
  return (
    <div className="space-y-3">
      <ul aria-label="How they ended" className="flex flex-wrap gap-2 text-xs">
        {stageCounts(traces).map((c) => (
          <li key={c.stage} className="rounded bg-slate-800 px-2 py-1">
            <span className={stageTone(c.stage)}>{STAGE_LABELS[c.stage]}</span>
            <span className="ml-1 text-slate-500">{c.count}</span>
          </li>
        ))}
      </ul>
      <ol className="max-h-[28rem] divide-y divide-slate-800 overflow-y-auto">
        {traces.map((t) => (
          <CloseRow key={t.decisionId} trace={t} />
        ))}
      </ol>
    </div>
  )
}

/** One close: when, which market, how fast it was read, and every path. */
function CloseRow({ trace }: { trace: CloseTrace }) {
  return (
    <li className="py-2 text-sm">
      <div className="flex flex-wrap items-baseline gap-x-3 text-slate-300">
        <span className="font-medium">{closeTime(trace.closedAt)}</span>
        <span>
          {labelOf(trace.symbol)} {trace.timeframe}
        </span>
        <span className="text-xs text-slate-500">
          read {formatSeconds(trace.readSeconds)} after the close
          {trace.aiLatencyMs !== null &&
            `, AI ${formatSeconds(Math.round(trace.aiLatencyMs / 1000))}`}
        </span>
      </div>
      <ul className="mt-1 space-y-0.5 pl-3">
        {trace.paths.map((p, i) => {
          const reason = pathReason(p)
          return (
            <li key={`${p.kind}-${p.ideaId ?? i}`} className="flex flex-wrap gap-x-2">
              <span className="text-slate-500">{p.kind === 'READ' ? 'Read' : 'Idea'}</span>
              <span className={stageTone(p.stage)}>{STAGE_LABELS[p.stage]}</span>
              {reason && <span className="text-slate-400">{reason}</span>}
              {p.secondsFromClose !== null && p.stage !== 'NOT_READ' && p.stage !== 'PASSED' && (
                <span className="text-xs text-slate-500">+{formatSeconds(p.secondsFromClose)}</span>
              )}
            </li>
          )
        })}
      </ul>
    </li>
  )
}
