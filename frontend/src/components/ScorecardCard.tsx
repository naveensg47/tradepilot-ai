import { formatWhen } from '../lib/format'
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { fetchScorecard } from '../api/insightsApi'
import type { Prediction, ScoreLine } from '../api/insightsTypes'
import { useNow } from '../hooks/useNow'
import { useDateFilter } from '../hooks/useDateFilter'
import { CallFeedbackButtons } from './CallFeedbackButtons'
import { whenText } from '../lib/dateFilter'
import { DateFilterBar } from './DateFilterBar'
import { SectionHeader } from './SectionHeader'
import {
  RESULT_LABELS,
  RESULT_TONES,
  levelsLine,
  lineHeadline,
  outcomeLine,
  pointsTone,
  price,
  shortName,
  signedPoints,
  winRateText,
} from '../lib/scorecard'

/** Ready-made periods; the totals always need a period, so there is no "Latest". */
const PERIODS = ['today', 'yesterday', '7d', '30d'] as const

/** Calls listed under the totals until the trader asks for all of them. */
const SHOWN = 8

/**
 * "The AI's ideas on paper" (ADR-0036, laid out for scanning in ADR-0040): every prediction the autopilot
 * made in the period and what the market then did. Big numbers first (ideas right, net points, calls,
 * targets hit), then one row per market, then each call with a green Buy or red Sell, its levels,
 * its result and the points it kept. It scores the predictions themselves, filled on the exchange
 * or not, before fees, so it never says "win rate": that is kept for placed trades (ADR-0164).
 */
export function ScorecardCard() {
  const dates = useDateFilter('calls', '7d')
  const [showAll, setShowAll] = useState(false)
  const now = useNow(30_000)
  const card = useQuery({
    queryKey: ['insights', 'scorecard', dates.range],
    queryFn: () => fetchScorecard(dates.range),
    refetchInterval: 60_000,
  })
  const data = card.data
  const [all, ...markets] = data?.lines ?? []
  return (
    <section aria-label="Your calls" className="surface space-y-5 p-5">
      <SectionHeader
        icon="target"
        title="The AI's ideas on paper"
        subtitle="Every buy or sell call and how it would have ended, traded or not"
      >
        <DateFilterBar label="Period" state={dates} presets={PERIODS} />
      </SectionHeader>
      {card.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {card.error && <p className="text-sm text-rose-300">Could not load the calls.</p>}
      {data && all && (
        <>
          {data.truncated && (
            <p role="alert" className="rounded-lg bg-amber-500/10 p-3 text-sm text-amber-200">
              This period had more calls than one card can read, so the oldest are left out and the
              totals are only partial. Pick a shorter period for exact totals.
            </p>
          )}
          <p className="sr-only">{lineHeadline(all)}</p>
          <Tiles line={all} />
          {!!data.repeats && (
            <p className="text-xs text-slate-400">
              {data.repeats === 1
                ? '1 idea was given twice at the same moment and counts once.'
                : `${data.repeats} ideas were given twice at the same moment and count once.`}
            </p>
          )}
          {markets.length > 0 && <MarketTable lines={markets} />}
          {data.predictions.length === 0 ? (
            <p className="text-sm text-slate-400">No calls in this period yet.</p>
          ) : (
            <ul className="divide-y divide-slate-800/80">
              {data.predictions.slice(0, showAll ? undefined : SHOWN).map((p) => (
                <CallRow key={p.decisionId} call={p} now={now} />
              ))}
            </ul>
          )}
          {!showAll && data.predictions.length > SHOWN && (
            <button
              type="button"
              onClick={() => setShowAll(true)}
              className="text-sm text-sky-300 hover:underline"
            >
              Show all {data.predictions.length} calls
            </button>
          )}
          <p className="text-xs text-slate-500">
            Measured on live prices for every call, before fees. What your placed trades made is on{' '}
            <Link to="/positions" className="text-sky-300 hover:underline">
              Trades
            </Link>
            .
          </p>
          {data.assumptions && data.assumptions.length > 0 && (
            <details className="text-xs text-slate-500">
              <summary className="cursor-pointer">How these paper results are measured</summary>
              <ul className="mt-2 list-disc space-y-1 pl-5">
                {data.assumptions.map((a) => (
                  <li key={a}>{a}</li>
                ))}
              </ul>
              {data.assumptionsVersion && (
                <p className="mt-1">Rules version {data.assumptionsVersion}</p>
              )}
            </details>
          )}
        </>
      )}
    </section>
  )
}

/** The four big numbers of the period. */
function Tiles({ line }: { line: ScoreLine }) {
  const tiles = [
    {
      label: 'Ideas right',
      value: winRateText(line),
      hint: `${line.wins} right · ${line.losses} wrong`,
      tone: '',
    },
    {
      label: 'Net points',
      value: signedPoints(line.netPoints),
      hint: `${signedPoints(line.pointsWon)} / ${signedPoints(-line.pointsLost)}`,
      tone: pointsTone(line.netPoints),
    },
    {
      label: 'Calls',
      value: String(line.calls),
      hint: `${line.waitingOrLive} open · ${line.missed} missed entry`,
      tone: '',
    },
    {
      label: 'Targets hit',
      value: `${line.tp1Hits} / ${line.tp2Hits} / ${line.tp3Hits}`,
      hint: 'TP1 / TP2 / TP3',
      tone: '',
    },
  ]
  return (
    <dl className="grid grid-cols-2 gap-3 lg:grid-cols-4">
      {tiles.map((t) => (
        <div key={t.label} className="rounded-xl bg-slate-950/60 p-4 ring-1 ring-slate-800/80">
          <dt className="text-xs text-slate-400">{t.label}</dt>
          <dd className={`mt-1 text-2xl font-semibold tabular-nums ${t.tone}`}>{t.value}</dd>
          <dd className="text-xs text-slate-500">{t.hint}</dd>
        </div>
      ))}
    </dl>
  )
}

/** One row per market with its own totals. */
function MarketTable({ lines }: { lines: readonly ScoreLine[] }) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-sm whitespace-nowrap tabular-nums [&_td]:px-1.5 [&_th]:px-1.5">
        <thead className="text-left text-xs text-slate-400">
          <tr>
            <th className="py-1 font-normal">Market</th>
            <th className="py-1 text-right font-normal">Calls</th>
            <th className="py-1 text-right font-normal">Right</th>
            <th className="py-1 text-right font-normal">Wrong</th>
            <th className="py-1 text-right font-normal">Share right</th>
            <th className="py-1 text-right font-normal">Net</th>
            <th className="py-1 text-right font-normal">TP1 / TP2 / TP3</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-800/80">
          {lines.map((line) => (
            <tr key={line.symbol}>
              <td className="py-1.5 font-medium">{shortName(line.symbol)}</td>
              <td className="py-1.5 text-right">{line.calls}</td>
              <td className="py-1.5 text-right text-emerald-300">{line.wins}</td>
              <td className="py-1.5 text-right text-rose-300">{line.losses}</td>
              <td className="py-1.5 text-right">{winRateText(line)}</td>
              <td className={`py-1.5 text-right ${pointsTone(line.netPoints)}`}>
                {signedPoints(line.netPoints)}
              </td>
              <td className="py-1.5 text-right text-slate-300">
                {line.tp1Hits} / {line.tp2Hits} / {line.tp3Hits}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** One call: side and market, its levels, what happened, the points and when. */
function CallRow({ call: p, now }: { call: Prediction; now: number }) {
  const sell = p.direction === 'SHORT'
  return (
    <li className="grid grid-cols-[auto_1fr_auto] items-center gap-x-3 gap-y-0.5 py-2.5 text-sm">
      <span
        className={`row-span-2 w-12 rounded-md py-1 text-center text-xs font-semibold ${
          sell ? 'bg-rose-500/15 text-rose-300' : 'bg-emerald-500/15 text-emerald-300'
        }`}
      >
        {sell ? 'Sell' : 'Buy'}
      </span>
      <span className="font-medium">
        {shortName(p.symbol)} at <span className="tabular-nums">{price(p.entry)}</span>
      </span>
      <span className="flex items-center justify-end gap-2">
        <span className={`font-semibold tabular-nums ${pointsTone(p.points)}`}>
          {p.points === null ? '' : signedPoints(p.points)}
        </span>
        <span className={`rounded px-1.5 py-0.5 text-xs ${RESULT_TONES[p.result]}`}>
          {RESULT_LABELS[p.result]}
        </span>
      </span>
      <span className="font-mono text-xs text-slate-400 tabular-nums">{levelsLine(p)}</span>
      <span className="text-right text-xs text-slate-500" title={formatWhen(p.madeAt)}>
        {whenText(p.madeAt, now)}
      </span>
      <span className="col-start-2 col-end-4 flex flex-wrap items-center justify-between gap-x-3 gap-y-1 text-xs text-slate-400">
        {outcomeLine(p)}
        <CallFeedbackButtons decisionId={p.decisionId} />
      </span>
    </li>
  )
}
