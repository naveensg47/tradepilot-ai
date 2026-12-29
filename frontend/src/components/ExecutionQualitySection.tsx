import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import type { Venue } from '../api/venueApi'
import { fetchExecution } from '../api/reportsApi'
import type { ExecutionLine, ExecutionQualityReport, ReportPeriod } from '../api/reportsTypes'
import { OPENS_CLASS, useOpenOnClick } from '../hooks/useOpenOnClick'
import { formatSignedUsd } from '../lib/money'
import { formatPct, formatSeconds, formatSlippage, labelOf, slippageTone } from '../lib/opportunity'
import { tradePath } from '../lib/trades'
import { formatR } from '../lib/whatIf'

/**
 * Reports › Order quality (ADR-0063): how close fills landed to the planned entry, how fast
 * orders went out and filled, and how many entries never filled.
 */
export function ExecutionQualitySection({
  period,
  venue,
}: {
  period: ReportPeriod
  venue: Venue | undefined
}) {
  const report = useQuery({
    queryKey: ['reports', 'execution', period, venue],
    queryFn: () => fetchExecution(period, venue),
    refetchInterval: 60_000,
  })
  return (
    <section
      aria-label="Order quality"
      className="space-y-4 rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <div>
        <h2 className="text-lg font-semibold">🎯 Order quality</h2>
        <p className="text-sm text-slate-400">
          Did the autopilot get the price it planned, and fast? Covers every order it sent.
        </p>
      </div>
      {report.isPending && <p className="text-slate-400">Loading…</p>}
      {report.error && <p className="text-rose-300">Could not load order quality.</p>}
      {report.data && <ExecutionBody report={report.data} />}
    </section>
  )
}

/** Plain note for entries filled now from orders sent in an earlier period (R10). */
function earlierText(count: number): string {
  return `${count} ${count === 1 ? 'entry' : 'entries'} sent before this period filled during it; ${count === 1 ? 'it counts' : 'they count'} in the period ${count === 1 ? 'it was' : 'they were'} sent.`
}

/** Tiles, tables and reasons. */
function ExecutionBody({ report }: { report: ExecutionQualityReport }) {
  const openOnClick = useOpenOnClick()
  if (report.ordersApplicable === false) {
    return (
      <p className="text-sm text-slate-400">
        Not applicable: in paper mode the autopilot sends no orders to Delta. Paper results are in
        The AI's ideas on paper, on the Autopilot page.
      </p>
    )
  }
  const earlier = report.filledFromEarlier ?? 0
  if (report.sent === 0) {
    return (
      <p className="text-sm text-slate-400">
        No orders sent in this period yet.
        {earlier > 0 && ` ${earlierText(earlier)}`}
      </p>
    )
  }
  return (
    <div className="space-y-4">
      <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
        <Tile
          label="Entries filled"
          value={formatPct(report.fillRatePct)}
          note={`${report.filled} filled · ${report.unfilled} never filled · ${report.rejected} refused`}
        />
        <Tile
          label="Price vs. plan"
          value={report.averageSlippageR === null ? '–' : formatR(-report.averageSlippageR)}
          note={`${formatPct(report.betterOrEqualPct)} at the planned price or better`}
        />
        <Tile
          label="Idea to order"
          value={formatSeconds(report.signalToSendMedianSeconds)}
          note={`Usual time; slow cases ${formatSeconds(report.signalToSendP90Seconds)}`}
        />
        <Tile
          label="Order to fill"
          value={formatSeconds(report.sendToFillMedianSeconds)}
          note={`Usual time; slow cases ${formatSeconds(report.sendToFillP90Seconds)}`}
        />
      </div>
      <p className="text-xs text-slate-500">
        Fees paid {formatSignedUsd(-report.totalFees)}
        {report.averageFeesR !== null &&
          `, about ${(report.averageFeesR * 100).toFixed(0)}% of the money each trade risked`}
        {(report.feesUnknown ?? 0) > 0 &&
          ` (fees unknown for ${report.feesUnknown} closed trade${report.feesUnknown === 1 ? '' : 's'}, not counted as zero)`}
        . Price vs. plan is in R (1 R = the planned risk); below zero means fills cost money.
        {earlier > 0 && ` ${earlierText(earlier)}`}
      </p>
      <LineTable title="By instrument" lines={report.bySymbol} />
      <LineTable title="By how the trade started" lines={report.bySource} />
      {report.topRejectReasons.length > 0 && (
        <div>
          <h3 className="mb-1 text-sm font-semibold text-slate-300">Why Delta refused orders</h3>
          <ul className="list-disc space-y-0.5 pl-5 text-sm text-slate-300">
            {report.topRejectReasons.map((r) => (
              <li key={r.reason}>
                {r.reason} <span className="text-slate-500">×{r.count}</span>
              </li>
            ))}
          </ul>
        </div>
      )}
      {report.recent.length > 0 && (
        <details className="text-sm">
          <summary className="cursor-pointer text-slate-400">Recent orders</summary>
          <table className="mt-2 w-full text-sm">
            <thead className="text-left text-xs text-slate-500">
              <tr>
                <th className="py-1 font-normal">Instrument</th>
                <th className="py-1 font-normal">Status</th>
                <th className="py-1 text-right font-normal">Planned</th>
                <th className="py-1 text-right font-normal">Filled</th>
                <th className="py-1 text-right font-normal">Difference</th>
              </tr>
            </thead>
            <tbody>
              {report.recent.map((o) => (
                <tr
                  key={o.tradeId}
                  className={`border-t border-slate-800 ${OPENS_CLASS}`}
                  {...openOnClick(tradePath(o.tradeId))}
                >
                  <td className="py-1.5">
                    <Link to={tradePath(o.tradeId)} className="hover:underline">
                      {labelOf(o.symbol)}
                    </Link>
                  </td>
                  <td className="py-1.5 text-slate-400">{labelOf(o.status)}</td>
                  <td className="py-1.5 text-right">{o.plannedEntry}</td>
                  <td className="py-1.5 text-right">{o.entryPrice ?? '–'}</td>
                  <td className={`py-1.5 text-right ${slippageTone(o.slippagePoints)}`}>
                    {formatSlippage(o.slippagePoints)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </details>
      )}
    </div>
  )
}

/** One table of execution lines. */
function LineTable({ title, lines }: { title: string; lines: ExecutionLine[] }) {
  if (lines.length === 0) return null
  return (
    <div>
      <h3 className="mb-1 text-sm font-semibold text-slate-300">{title}</h3>
      <table className="w-full text-sm">
        <thead className="text-left text-xs text-slate-500">
          <tr>
            <th className="py-1 font-normal" />
            <th className="py-1 text-right font-normal">Sent</th>
            <th className="py-1 text-right font-normal">Filled</th>
            <th className="py-1 text-right font-normal">Usual difference (points)</th>
            <th className="hidden py-1 text-right font-normal sm:table-cell">Worst</th>
          </tr>
        </thead>
        <tbody>
          {lines.map((l) => (
            <tr key={l.key} className="border-t border-slate-800">
              <td className="py-1.5">{labelOf(l.key)}</td>
              <td className="py-1.5 text-right">{l.sent}</td>
              <td className="py-1.5 text-right">{formatPct(l.fillRatePct)}</td>
              <td className={`py-1.5 text-right ${slippageTone(l.medianSlippagePoints)}`}>
                {formatSlippage(l.medianSlippagePoints)}
              </td>
              <td
                className={`hidden py-1.5 text-right sm:table-cell ${slippageTone(l.worstSlippagePoints)}`}
              >
                {formatSlippage(l.worstSlippagePoints)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** One number with a label and a short note. */
function Tile({ label, value, note }: { label: string; value: string; note: string }) {
  return (
    <div className="rounded-lg border border-slate-800 bg-slate-950 p-3">
      <p className="text-xs text-slate-400">{label}</p>
      <p className="mt-1 text-xl font-semibold text-white">{value}</p>
      <p className="mt-1 text-xs text-slate-500">{note}</p>
    </div>
  )
}
