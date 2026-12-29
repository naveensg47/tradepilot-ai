import { PageTabs } from '../components/PageTabs'
import { RESULTS_TABS } from '../lib/areas'
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchOwnTrades, OWN_TRADES_KEY } from '../api/ownTradesApi'
import type { OwnTradeLine, OwnTradesReport, OwnTradesSplit } from '../api/ownTradesTypes'
import { HabitList } from '../components/HabitList'
import { OwnTradesUpload } from '../components/OwnTradesUpload'
import { ResultCurve } from '../components/ResultCurve'
import { RulesReplayCard } from '../components/RulesReplayCard'
import { SideBadge } from '../components/SideBadge'
import { WorkspaceTitle } from '../components/Workspace'
import { formatNumber, formatWhen } from '../lib/format'
import { formatSignedUsd, moneyTone } from '../lib/money'
import {
  breakEvenWinPct,
  cautions,
  groupLabel,
  HABIT_TITLES,
  resultLine,
  runningResult,
  SPLITS,
} from '../lib/ownTrades'

/**
 * My own trades (/my-trades, ADR-0160): the trader uploads the history files Delta exports and sees
 * which habits cost money. Rules in code find them; no AI is asked. The autopilot's trades are on
 * Trades and Reports and never appear here.
 */
export function OwnTradesPage() {
  const report = useQuery({ queryKey: OWN_TRADES_KEY, queryFn: fetchOwnTrades })
  return (
    <div className="max-w-5xl space-y-5">
      <WorkspaceTitle area="Results" title="My own trades" />
      <PageTabs label="Results" tabs={RESULTS_TABS} />
      <p className="text-sm text-slate-400">
        Trades you placed yourself on Delta, and what they say about your habits.
      </p>
      {report.isPending && <p className="text-slate-400">Loading…</p>}
      {report.error && !report.data && (
        <p role="alert" className="text-rose-300">
          Could not load your trades. Reload the page to try again.
        </p>
      )}
      {!report.isPending && <OwnTradesUpload files={report.data?.files ?? []} />}
      {report.data && <Analysis report={report.data} />}
    </div>
  )
}

/** Everything below the files. */
function Analysis({ report }: { report: OwnTradesReport }) {
  const { totals } = report
  const points = runningResult(report.trades)
  return (
    <>
      {cautions(report).map((line) => (
        <p key={line} className="rounded-lg bg-amber-500/10 p-3 text-sm text-amber-200">
          {line}
        </p>
      ))}
      <div>
        <p className="text-lg">
          <span className={`font-semibold ${moneyTone(totals.net)}`}>
            {formatSignedUsd(totals.net)}
          </span>{' '}
          <span className="text-slate-300">{resultLine(totals)}</span>
        </p>
        <p className="mt-1 text-xs text-slate-400">
          {formatWhen(report.from)} to {formatWhen(report.to)}, {totals.tradingDays} trading{' '}
          {totals.tradingDays === 1 ? 'day' : 'days'}
        </p>
      </div>
      <KeyNumbers report={report} />
      <RulesReplayCard hasBalance={report.files.includes('ASSETS')} />
      <HabitList habits={report.habits} totals={totals} />
      {points.length > 1 && <ResultCurve points={points} up={totals.net >= 0} />}
      <Splits report={report} />
      <TradeTable trades={report.trades} />
    </>
  )
}

/** Six numbers that matter most for trades placed by hand. */
function KeyNumbers({ report }: { report: OwnTradesReport }) {
  const { totals } = report
  const needed = breakEvenWinPct(totals)
  const minutes = (value: number | null) => (value == null ? '–' : `${formatNumber(value, 0)} min`)
  return (
    <section aria-label="Key numbers" className="report-grid grid grid-cols-2 md:grid-cols-3">
      <Tile
        label="Trades won"
        value={`${((100 * totals.wins) / totals.trades).toFixed(0)}%`}
        note={
          needed == null
            ? `${totals.wins} of ${totals.trades}`
            : `${needed.toFixed(0)}% needed to break even`
        }
      />
      <Tile
        label="Average win and loss"
        value={`${formatSignedUsd(totals.averageWin)} / ${formatSignedUsd(totals.averageLoss)}`}
        note="After fees"
      />
      <Tile
        label="Usual size"
        value={
          totals.typicalTimesBalance == null
            ? '–'
            : `${formatNumber(totals.typicalTimesBalance, 0)}× balance`
        }
        note={
          totals.typicalLossPct == null
            ? 'Needs Asset History'
            : `One loss usually took ${totals.typicalLossPct.toFixed(0)}% of your balance`
        }
      />
      <Tile
        label="Usual time in a trade"
        value={minutes(totals.typicalMinutesWon)}
        note={`When you won. When you lost: ${minutes(totals.typicalMinutesLost)}`}
      />
      <Tile
        label="Trades per day"
        value={formatNumber(totals.trades / totals.tradingDays, 0)}
        note={`${totals.mostTradesInADay} on the busiest day`}
      />
      <Tile
        label="Money put in"
        value={totals.deposited == null ? '–' : formatSignedUsd(totals.deposited).replace('+', '')}
        note={
          totals.withdrawn == null
            ? 'Needs Asset History'
            : `${formatSignedUsd(totals.withdrawn).replace('+', '')} taken out`
        }
      />
    </section>
  )
}

/** One number with a label and a short note. */
function Tile({ label, value, note }: { label: string; value: string; note: string }) {
  return (
    <div>
      <p className="text-xs text-slate-400">{label}</p>
      <p className="mt-1 text-lg font-semibold text-white tabular-nums">{value}</p>
      <p className="mt-1 text-xs text-slate-400">{note}</p>
    </div>
  )
}

/** The trades split one way at a time, with a bar left of zero for a loss and right for a gain. */
function Splits({ report }: { report: OwnTradesReport }) {
  const [split, setSplit] = useState<OwnTradesSplit>('MARKET')
  const lines = report.splits[split]
  const largest = Math.max(...lines.map((l) => Math.abs(l.net)), 0.01)
  return (
    <section aria-labelledby="splits-title" className="surface p-4 sm:p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="splits-title" className="text-base font-semibold text-slate-100">
          Where you won and lost
        </h2>
        <div role="group" aria-label="Split by" className="flex flex-wrap gap-1">
          {SPLITS.map((s) => (
            <button
              key={s.key}
              type="button"
              aria-pressed={split === s.key}
              onClick={() => setSplit(s.key)}
              className={`rounded-md px-3 py-1.5 text-sm ${
                split === s.key ? 'bg-slate-700 text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              {s.label}
            </button>
          ))}
        </div>
      </div>
      <p className="mt-1 text-xs text-slate-400">
        {SPLITS.find((s) => s.key === split)?.note} A row with few trades says little.
      </p>
      {lines.length === 0 ? (
        <p className="mt-3 text-sm text-slate-300">Add Asset History to see this.</p>
      ) : (
        <table className="mt-3 w-full text-sm tabular-nums">
          <thead className="text-left text-xs text-slate-400">
            <tr>
              <th className="py-1 font-normal">Group</th>
              <th className="py-1 text-right font-normal">Trades</th>
              <th className="py-1 text-right font-normal">Won</th>
              <th className="hidden py-1 text-right font-normal sm:table-cell">Average</th>
              <th className="py-1 text-right font-normal">Result</th>
              <th aria-hidden className="hidden w-1/4 md:table-cell" />
            </tr>
          </thead>
          <tbody>
            {lines.map((line) => (
              <tr key={line.key} className="border-t border-slate-800">
                <td className="py-2 pr-2">{groupLabel(split, line.key)}</td>
                <td className="py-2 text-right">{line.trades}</td>
                <td className="py-2 text-right">{((100 * line.wins) / line.trades).toFixed(0)}%</td>
                <td className="hidden py-2 text-right sm:table-cell">
                  {formatSignedUsd(line.average)}
                </td>
                <td className={`py-2 text-right ${moneyTone(line.net)}`}>
                  {formatSignedUsd(line.net)}
                </td>
                <td aria-hidden className="hidden pl-5 md:table-cell">
                  <NetBar net={line.net} largest={largest} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  )
}

/** A bar that grows left from the middle for a loss and right for a gain. */
function NetBar({ net, largest }: { net: number; largest: number }) {
  const width = `${(Math.abs(net) / largest) * 50}%`
  return (
    <span className="relative block h-2">
      <span className="absolute inset-y-[-3px] left-1/2 w-px bg-slate-600" />
      <span
        className={`absolute inset-y-0 ${
          net >= 0 ? 'left-1/2 rounded-r bg-emerald-400' : 'right-1/2 rounded-l bg-rose-400'
        }`}
        style={{ width }}
      />
    </span>
  )
}

/** Rows shown at first, and added with each press of the button. */
const ROWS = 20

/** Every trade, newest first, with the habits it showed. */
function TradeTable({ trades }: { trades: OwnTradeLine[] }) {
  const [shown, setShown] = useState(ROWS)
  return (
    <section aria-labelledby="own-trades-title" className="surface p-4 sm:p-5">
      <h2 id="own-trades-title" className="text-base font-semibold text-slate-100">
        Every trade
      </h2>
      <div className="mt-2 overflow-x-auto">
        <table className="w-full text-sm tabular-nums">
          <thead className="text-left text-xs text-slate-400">
            <tr>
              <th className="py-1 pr-3 font-normal">Opened</th>
              <th className="py-1 pr-3 font-normal">Trade</th>
              <th className="py-1 pr-3 text-right font-normal">Result</th>
              <th className="py-1 pr-3 text-right font-normal">Entry and exit</th>
              <th className="py-1 pr-3 text-right font-normal">Size</th>
              <th className="py-1 font-normal">Habits</th>
            </tr>
          </thead>
          <tbody>
            {trades.slice(0, shown).map((trade) => (
              <tr
                key={`${trade.contract} ${trade.openedAt}`}
                className="border-t border-slate-800 align-top"
              >
                <td className="py-2 pr-3 whitespace-nowrap">{formatWhen(trade.openedAt)}</td>
                <td className="py-2 pr-3 whitespace-nowrap">
                  <SideBadge sell={trade.side === 'SHORT'} /> {trade.contract}
                </td>
                <td className={`py-2 pr-3 text-right whitespace-nowrap ${moneyTone(trade.net)}`}>
                  {formatSignedUsd(trade.net)}
                </td>
                <td className="py-2 pr-3 text-right whitespace-nowrap">
                  {formatNumber(trade.entryPrice)} → {formatNumber(trade.exitPrice)}
                </td>
                <td className="py-2 pr-3 text-right whitespace-nowrap">
                  {trade.timesBalance == null ? '–' : `${formatNumber(trade.timesBalance, 0)}×`}
                </td>
                <td className="min-w-52 py-2 text-xs text-slate-400">
                  {trade.habits.map((h) => HABIT_TITLES[h]).join(', ')}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {trades.length > shown && (
        <button
          type="button"
          onClick={() => setShown(shown + ROWS)}
          className="desk-link mt-3"
        >{`Show more (${trades.length - shown} left)`}</button>
      )}
    </section>
  )
}
