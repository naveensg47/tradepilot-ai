import { PageTabs } from '../components/PageTabs'
import { RESULTS_TABS } from '../lib/areas'
import { WorkspaceTitle } from '../components/Workspace'
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchGoLive, fetchPerformance } from '../api/reportsApi'
import type {
  GoLiveCheck,
  GoLiveReadiness,
  GroupLine,
  PerformanceReport,
  ReportPeriod,
} from '../api/reportsTypes'
import { AccountPicker } from '../components/AccountPicker'
import { AiBaselineSection } from '../components/AiBaselineSection'
import { CloseTraceSection } from '../components/CloseTraceSection'
import { ExecutionQualitySection } from '../components/ExecutionQualitySection'
import { MapReplaySection } from '../components/MapReplaySection'
import { OpportunityFunnelSection } from '../components/OpportunityFunnelSection'
import { ResultCurve } from '../components/ResultCurve'
import { WhatIfSection } from '../components/WhatIfSection'
import { useAccountChoice } from '../hooks/useAccountChoice'
import { formatSignedUsd, moneyTone, wonCount, wonShare } from '../lib/money'
import {
  feeWaterfall,
  groupsReconcile,
  totalsReconcile,
  marketKindLabel,
  provenanceLine,
  sideLabel,
  sampleWarning,
  headline,
  profitFactorLabel,
  streakLabel,
} from '../lib/reports'

/** The period tabs, and how each reads inside a sentence. */
const PERIODS: { value: ReportPeriod; label: string; phrase: string }[] = [
  { value: 'week', label: '7 days', phrase: 'in the last 7 days' },
  { value: 'month', label: '30 days', phrase: 'in the last 30 days' },
  { value: 'quarter', label: '90 days', phrase: 'in the last 90 days' },
  { value: 'all', label: 'All time', phrase: 'since the first trade' },
]

/**
 * Reports (/reports, Phase 5, ADR-0055): how the autopilot's trades did, and whether its testnet
 * record is good enough for real money yet; where ideas are lost, order quality and the trade-map
 * replay (ADR-0063); and the "what if" replay of the AI's calls (ADR-0058).
 */
export function ReportsPage() {
  const [period, setPeriod] = useState<ReportPeriod>('month')
  const choice = useAccountChoice()
  const account = choice.account
  const report = useQuery({
    queryKey: ['reports', 'performance', period, account],
    queryFn: () => fetchPerformance(period, account),
    enabled: choice.ready,
    refetchInterval: 60_000,
  })
  const goLive = useQuery({
    queryKey: ['reports', 'go-live'],
    queryFn: fetchGoLive,
    refetchInterval: 300_000,
  })
  return (
    <div className="max-w-5xl space-y-6">
      <WorkspaceTitle area="Results" title="Reports" />
      <PageTabs label="Results" tabs={RESULTS_TABS} />
      <div className="flex flex-wrap items-end justify-between gap-3">
        <p className="text-sm text-slate-400">The autopilot's closed trades.</p>
        <div
          role="tablist"
          aria-label="Period"
          className="flex flex-wrap rounded-lg bg-slate-900 p-1"
        >
          {PERIODS.map((p) => (
            <button
              key={p.value}
              role="tab"
              aria-selected={period === p.value}
              onClick={() => setPeriod(p.value)}
              className={`rounded-md px-3 py-1.5 text-sm ${
                period === p.value ? 'bg-slate-700 text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              {p.label}
            </button>
          ))}
        </div>
      </div>
      <AccountPicker choice={choice} />
      {report.isPending && <p className="text-slate-400">Loading…</p>}
      {report.error && <p className="text-rose-300">Could not load the report.</p>}
      {report.data && (
        <Performance
          report={report.data}
          period={PERIODS.find((p) => p.value === period)!.phrase}
        />
      )}
      {goLive.data && <GoLive readiness={goLive.data} />}
      {choice.ready && <OpportunityFunnelSection period={period} venue={account} />}
      <CloseTraceSection />
      <AiBaselineSection />
      {choice.ready && <ExecutionQualitySection period={period} venue={account} />}
      <MapReplaySection />
      <WhatIfSection />
    </div>
  )
}

/** Headline, number tiles, curve, per-instrument table and discipline record. */
function Performance({ report, period }: { report: PerformanceReport; period: string }) {
  return (
    <>
      {report.mode === 'PAPER' && (
        <p className="rounded-lg bg-sky-500/10 p-3 text-sm text-sky-200">
          You are in paper mode: these numbers are trades sent to Delta only. Paper results are in
          The AI's ideas on paper, on the Autopilot page.
        </p>
      )}
      <p className="text-xs text-slate-400" data-testid="report-provenance">
        {provenanceLine(report)}
      </p>
      {sampleWarning(report.trades) && (
        <p className="text-sm text-amber-300">{sampleWarning(report.trades)}</p>
      )}
      <p className="text-lg">
        <span className={moneyTone(report.netPnl)}>{formatSignedUsd(report.netPnl)}</span>{' '}
        <span className="text-slate-300">{headline(report)}</span>
      </p>
      <section aria-label="Key numbers" className="report-grid grid grid-cols-2 md:grid-cols-4">
        <Tile
          label="Trades won"
          value={wonShare({ count: report.trades, wins: report.wins })}
          note={`${wonCount({ count: report.trades, wins: report.wins })}, ${period}`}
        />
        <Tile
          label="Average per trade"
          value={formatSignedUsd(report.expectancy)}
          tone={moneyTone(report.expectancy)}
          note={
            report.expectancyR == null
              ? 'Expectancy after recorded fees'
              : `${report.expectancyR > 0 ? '+' : ''}${report.expectancyR.toFixed(2)}R of the risk taken`
          }
        />
        <Tile
          label="Profit factor"
          value={report.profitFactor == null ? '–' : report.profitFactor.toFixed(2)}
          note={profitFactorLabel(report.profitFactor, report.trades)}
        />
        <Tile
          label="Deepest fall"
          value={
            report.maxDrawdownPct == null
              ? formatSignedUsd(-report.maxDrawdown)
              : `${report.maxDrawdownPct.toFixed(1)}%`
          }
          note={`${formatSignedUsd(-report.maxDrawdown)} from a high`}
        />
        <Tile
          label="Average win"
          value={formatSignedUsd(report.averageWin)}
          tone={moneyTone(report.averageWin)}
          note={`Best ${formatSignedUsd(report.bestTrade)}`}
        />
        <Tile
          label="Average loss"
          value={formatSignedUsd(report.averageLoss)}
          tone={moneyTone(report.averageLoss)}
          note={`Worst ${formatSignedUsd(report.worstTrade)}`}
        />
        <Tile
          label="Streak now"
          value={streakLabel(report.currentStreak)}
          note={`Longest: ${report.longestWinStreak} wins, ${report.longestLossStreak} losses`}
        />
        <Tile
          label={report.feesUnknown === 0 ? 'Fees paid' : 'Recorded fees'}
          value={formatSignedUsd(-report.fees)}
          note={
            report.feesUnknown == null
              ? 'Coverage unavailable'
              : report.feesUnknown > 0
                ? `Not known for ${report.feesUnknown} trade${report.feesUnknown === 1 ? '' : 's'}`
                : 'Already in every number'
          }
        />
      </section>
      <FeeWaterfall report={report} />
      {report.equityCurve.length > 1 && (
        <ResultCurve points={report.equityCurve} up={report.netPnl >= 0} opens />
      )}
      {report.bySymbol.length > 0 ? (
        <BySymbol report={report} />
      ) : (
        report.trades > 0 && (
          <p className="text-sm text-slate-400">Instrument breakdown unavailable.</p>
        )
      )}
      {report.trades > 0 && !report.bySide?.length && (
        <p className="text-sm text-slate-400">Side breakdown unavailable.</p>
      )}
      {report.trades > 0 && report.bySide?.length ? (
        <GroupTable
          title="Buys vs sells"
          column="Side"
          lines={report.bySide}
          report={report}
          label={sideLabel}
        />
      ) : null}
      {report.trades > 0 && !report.byMarketKind?.length && (
        <p className="text-sm text-slate-400">Market kind breakdown unavailable.</p>
      )}
      {report.trades > 0 && report.byMarketKind?.length ? (
        <GroupTable
          title="By kind of market"
          column="Market when the trade was taken"
          lines={report.byMarketKind}
          report={report}
          label={marketKindLabel}
          note="The kind of market the app saw when it decided each trade."
        />
      ) : null}
      <Discipline report={report} />
    </>
  )
}

/**
 * Result before fees, the fees, and the result after fees as three bars (R18, U08), so the trader
 * sees how much of the profit the fees took. Bars are scaled to the largest of the three.
 */
function FeeWaterfall({ report }: { report: PerformanceReport }) {
  const fall = feeWaterfall(report)
  if (!fall) return null
  const largest = Math.max(...fall.steps.map((s) => Math.abs(s.value)), 0.01)
  return (
    <section aria-label="Fees" className="rounded-lg border border-slate-800 bg-slate-900 p-4">
      <h2 className="mb-2 text-sm font-semibold text-slate-300">What fees took</h2>
      <ul className="space-y-1.5 text-sm">
        {fall.steps.map((step) => (
          <li key={step.label} className="grid grid-cols-[7rem_1fr_6rem] items-center gap-2">
            <span className="text-slate-400">{step.label}</span>
            <span className="h-2 rounded bg-slate-800">
              <span
                className={`block h-2 rounded ${
                  step.kind === 'fees'
                    ? 'bg-amber-400'
                    : step.value >= 0
                      ? 'bg-emerald-400'
                      : 'bg-rose-400'
                }`}
                style={{ width: `${(Math.abs(step.value) / largest) * 100}%` }}
              />
            </span>
            <span className={`text-right tabular-nums ${moneyTone(step.value)}`}>
              {formatSignedUsd(step.value)}
            </span>
          </li>
        ))}
      </ul>
      {fall.note && <p className="mt-2 text-xs text-amber-300">{fall.note}</p>}
    </section>
  )
}

/** One number with a label and a short note. */
function Tile({
  label,
  value,
  note,
  tone = 'text-white',
}: {
  label: string
  value: string
  note: string
  tone?: string
}) {
  return (
    <div className="rounded-lg border border-slate-800 bg-slate-900 p-3">
      <p className="text-xs text-slate-400">{label}</p>
      <p className={`mt-1 text-xl font-semibold ${tone}`}>{value}</p>
      <p className="mt-1 text-xs text-slate-500">{note}</p>
    </div>
  )
}

/** The same numbers per instrument. */
function BySymbol({ report }: { report: PerformanceReport }) {
  return (
    <section
      aria-label="By instrument"
      className="rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <h2 className="mb-2 text-sm font-semibold text-slate-300">By instrument</h2>
      {!totalsReconcile(
        report.bySymbol.map((row) => ({ ...row, key: row.symbol })),
        report,
      ) && (
        <p className="mb-2 text-xs text-amber-300">
          Instrument counts or net results disagree with the total. Do not compare these
          instruments.
        </p>
      )}
      <table className="w-full text-sm">
        <thead className="text-left text-xs text-slate-500">
          <tr>
            <th className="py-1 font-normal">Instrument</th>
            <th className="py-1 text-right font-normal">Trades</th>
            <th className="py-1 text-right font-normal">Trades won</th>
            <th className="py-1 text-right font-normal">Average</th>
            <th className="py-1 text-right font-normal">Total</th>
          </tr>
        </thead>
        <tbody>
          {report.bySymbol.map((s) => (
            <tr key={s.symbol} className="border-t border-slate-800">
              <td className="py-1.5">{s.symbol}</td>
              <td className="py-1.5 text-right">{s.trades}</td>
              <td className="py-1.5 text-right">{Math.round(s.winRatePct)}%</td>
              <td className={`py-1.5 text-right ${moneyTone(s.expectancy)}`}>
                {formatSignedUsd(s.expectancy)}
              </td>
              <td className={`py-1.5 text-right ${moneyTone(s.netPnl)}`}>
                {formatSignedUsd(s.netPnl)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}

/**
 * The same numbers split into groups (U08): buys vs sells, or the kind of market. Every row shows
 * its own trade count so a small group is easy to spot, and a table whose counts do not add up to
 * the total says so instead of showing numbers that disagree.
 */
function GroupTable({
  title,
  column,
  lines,
  report,
  label,
  note,
}: {
  title: string
  column: string
  lines: GroupLine[]
  report: PerformanceReport
  label: (key: string) => string
  note?: string
}) {
  return (
    <section aria-label={title} className="rounded-lg border border-slate-800 bg-slate-900 p-4">
      <h2 className="mb-1 text-sm font-semibold text-slate-300">{title}</h2>
      {note && <p className="mb-2 text-xs text-slate-400">{note}</p>}
      {!groupsReconcile(lines, report) && (
        <p className="mb-2 text-xs text-amber-300">
          These rows do not add up to the {report.trades} trades, wins or net result above. Do not
          compare these groups.
        </p>
      )}
      <table className="w-full text-sm">
        <thead className="text-left text-xs text-slate-500">
          <tr>
            <th className="py-1 font-normal">{column}</th>
            <th className="py-1 text-right font-normal">Trades</th>
            <th className="py-1 text-right font-normal">Trades won</th>
            <th className="py-1 text-right font-normal">Average</th>
            <th className="py-1 text-right font-normal">Total</th>
          </tr>
        </thead>
        <tbody>
          {lines.map((line) => (
            <tr key={line.key} className="border-t border-slate-800">
              <td className="py-1.5">{label(line.key)}</td>
              <td className="py-1.5 text-right">{line.trades}</td>
              <td className="py-1.5 text-right">
                {line.winRatePct == null ? 'Not recorded' : `${Math.round(line.winRatePct)}%`}
              </td>
              <td className={`py-1.5 text-right ${moneyTone(line.expectancy)}`}>
                {line.expectancy == null ? 'Not recorded' : formatSignedUsd(line.expectancy)}
              </td>
              <td className={`py-1.5 text-right ${moneyTone(line.netPnl)}`}>
                {line.trades === 0 ? '–' : formatSignedUsd(line.netPnl)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}

/** How the safety rules behaved. */
function Discipline({ report }: { report: PerformanceReport }) {
  const d = report.discipline
  return (
    <section
      aria-label="Discipline record"
      className="rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <h2 className="mb-2 text-sm font-semibold text-slate-300">Discipline record</h2>
      <ul className="grid gap-2 text-sm sm:grid-cols-2">
        <li className={d.tradesPastARule === 0 ? 'text-emerald-300' : 'text-rose-300'}>
          {d.tradesPastARule === 0
            ? '✓ No trade skipped its safety check'
            : `✗ ${d.tradesPastARule} trades skipped a safety check`}
        </li>
        <li className={d.mismatches === 0 ? 'text-emerald-300' : 'text-amber-300'}>
          {d.mismatches === 0
            ? '✓ App and Delta always agreed'
            : `! ${d.mismatches} times Delta showed something unexpected`}
        </li>
        <li className="text-slate-300">
          {d.blockedByRules} ideas blocked by the rules (score, news, limits), both accounts
        </li>
        <li className="text-slate-300">
          {d.safetyStops} safety stops (kill switch, daily limit, break after losses), both accounts
        </li>
      </ul>
    </section>
  )
}

/** The go-live checklist. */
function GoLive({ readiness }: { readiness: GoLiveReadiness }) {
  return (
    <section
      aria-label="Ready for real money"
      className={`space-y-3 rounded-lg border p-4 ${
        readiness.ready
          ? 'border-emerald-600/50 bg-emerald-950/30'
          : 'border-slate-800 bg-slate-900'
      }`}
    >
      <div>
        <h2 className="text-lg font-semibold">
          {readiness.ready ? '✅ Ready for real money' : 'Not ready for real money yet'}
        </h2>
        <p className="text-sm text-slate-400">
          Measured on testnet trades only; real-money trades never count here. Real money stays off
          until every check passes, and then starts at a quarter of the normal risk.
        </p>
      </div>
      <ul className="space-y-2">
        {readiness.checks.map((c) => (
          <CheckRow key={c.key} check={c} />
        ))}
      </ul>
    </section>
  )
}

/** One go-live check. */
function CheckRow({ check }: { check: GoLiveCheck }) {
  const icon = check.result === 'PASS' ? '✓' : check.result === 'NOT_YET' ? '○' : '–'
  const tone =
    check.result === 'PASS'
      ? 'text-emerald-300'
      : check.result === 'NOT_YET'
        ? 'text-amber-200'
        : 'text-slate-500'
  return (
    <li className="flex gap-3 text-sm">
      <span className={`w-4 font-bold ${tone}`} aria-hidden>
        {icon}
      </span>
      <span>
        <span className={tone}>{check.title}</span>
        <span className="block text-xs text-slate-400">{check.detail}</span>
      </span>
    </li>
  )
}
