import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchWhatIf } from '../api/reportsApi'
import type { WhatIfReport, WhatIfScenario } from '../api/reportsTypes'
import { formatR, rTone, rename, scenariosOf, WHAT_IF_GROUPS } from '../lib/whatIf'

/** Day ranges offered. */
const RANGES = [7, 14, 30] as const

/** Friendly names in findings and labels. */
const NAMES: Record<string, string> = { XAUTUSD: 'Gold', BTCUSD: 'Bitcoin' }

/**
 * Reports › What if (ADR-0058): the AI's finished calls replayed under other rules, in R (1 R =
 * the risk the call planned). Findings are proposals; nothing changes by itself.
 */
export function WhatIfSection() {
  const [days, setDays] = useState<number>(7)
  const report = useQuery({
    queryKey: ['reports', 'what-if', days],
    queryFn: () => fetchWhatIf(days),
    refetchInterval: 300_000,
  })
  return (
    <section
      aria-label="What if"
      className="space-y-4 rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold">🔁 What if</h2>
          <p className="text-sm text-slate-400">
            Every finished AI call, replayed under other rules. 1 R = the risk the call planned.
          </p>
        </div>
        <div role="tablist" aria-label="What-if days" className="flex rounded-lg bg-slate-950 p-1">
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
      </div>
      {report.isPending && <p className="text-slate-400">Loading…</p>}
      {report.error && <p className="text-rose-300">Could not load the what-if report.</p>}
      {report.data && <WhatIfBody report={report.data} />}
    </section>
  )
}

/** Findings first, then one small table per group. */
function WhatIfBody({ report }: { report: WhatIfReport }) {
  return (
    <div className="space-y-4">
      <p className="text-sm text-slate-300">
        {report.finishedCalls} finished call{report.finishedCalls === 1 ? '' : 's'},{' '}
        {report.openCalls} still open, {report.missedCalls} never reached the entry.
      </p>
      <div className="rounded-md border border-sky-800/60 bg-sky-950/30 p-3">
        <h3 className="text-sm font-semibold text-sky-200">What stands out</h3>
        <ul className="mt-1 list-disc space-y-1 pl-5 text-sm text-slate-200">
          {report.findings.map((f) => (
            <li key={f}>{rename(f, NAMES)}</li>
          ))}
        </ul>
        <p className="mt-2 text-xs text-slate-500">
          Proposals only: nothing changes by itself. The nightly review reads two weeks of these. A
          comparison needs {report.minCalls}+ finished calls on each side.
        </p>
      </div>
      {WHAT_IF_GROUPS.map(({ group, title }) => {
        const rows = scenariosOf(report.scenarios, group, NAMES)
        return rows.length === 0 ? null : <ScenarioTable key={group} title={title} rows={rows} />
      })}
    </div>
  )
}

/** One group of scenarios. */
function ScenarioTable({ title, rows }: { title: string; rows: WhatIfScenario[] }) {
  return (
    <div>
      <h3 className="mb-1 text-sm font-semibold text-slate-300">{title}</h3>
      <table className="w-full table-fixed text-sm">
        <thead className="text-left text-xs text-slate-500">
          <tr>
            <th className="w-2/5 py-1 font-normal">Rule</th>
            <th className="py-1 text-right font-normal">Calls</th>
            <th className="py-1 text-right font-normal">Win rate</th>
            <th className="py-1 text-right font-normal">Per call</th>
            <th className="py-1 text-right font-normal">Total</th>
            <th className="hidden py-1 text-right font-normal sm:table-cell">Worst dip</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((s) => (
            <tr key={s.key} className="border-t border-slate-800">
              <td className="py-1.5">{s.label}</td>
              <td className="py-1.5 text-right">{s.calls}</td>
              <td className="py-1.5 text-right">
                {s.winRatePct === null ? '–' : `${s.winRatePct.toFixed(0)}%`}
              </td>
              <td className={`py-1.5 text-right ${rTone(s.averageR)}`}>{formatR(s.averageR)}</td>
              <td className={`py-1.5 text-right ${rTone(s.totalR)}`}>{formatR(s.totalR)}</td>
              <td className="hidden py-1.5 text-right text-slate-400 sm:table-cell">
                {s.maxDrawdownR > 0 ? formatR(-s.maxDrawdownR) : '–'}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
