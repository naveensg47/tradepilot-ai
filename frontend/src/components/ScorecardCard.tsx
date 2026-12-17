import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchScorecard } from '../api/insightsApi'
import type { Prediction, ScoreLine } from '../api/insightsTypes'
import { useNow } from '../hooks/useNow'
import { CallFeedbackButtons } from './CallFeedbackButtons'
import { formatAge } from '../lib/format'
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

/** Periods the trader can pick, in days. */
const PERIODS = [1, 7, 30] as const

/** Calls listed under the totals. */
const SHOWN = 15

/**
 * "Calls and results" (ADR-0036, laid out for scanning in ADR-0040): every prediction the autopilot
 * made in the period and what the market then did. Big numbers first (win rate, net points, calls,
 * targets hit), then one row per market, then each call with a green Buy or red Sell, its levels,
 * its result and the points it kept. It scores the predictions themselves, filled on the exchange
 * or not, before fees.
 */
export function ScorecardCard() {
  const [days, setDays] = useState<number>(7)
  const now = useNow(30_000)
  const card = useQuery({
    queryKey: ['insights', 'scorecard', days],
    queryFn: () => fetchScorecard(days),
    refetchInterval: 60_000,
  })
  const data = card.data
  const [all, ...markets] = data?.lines ?? []
  return (
    <section aria-label="Your calls" className="surface space-y-5 p-5">
      <SectionHeader
        icon="target"
        title="Calls and results"
        subtitle="Every buy or sell call the AI made and how it ended"
      >
        <div
          role="group"
          aria-label="Period"
          className="flex gap-1 rounded-lg bg-slate-950/60 p-1 text-sm ring-1 ring-slate-800"
        >
          {PERIODS.map((p) => (
            <button
              key={p}
              type="button"
              aria-pressed={days === p}
              onClick={() => setDays(p)}
              className={`rounded-md px-3 py-1 ${days === p ? 'bg-sky-500/20 text-sky-100 shadow-sm' : 'text-slate-400 hover:text-slate-200'}`}
            >
              {p === 1 ? 'Today' : `${p} days`}
            </button>
          ))}
        </div>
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
          {markets.length > 0 && <MarketTable lines={markets} />}
          {data.predictions.length === 0 ? (
            <p className="text-sm text-slate-400">No calls in this period yet.</p>
          ) : (
            <ul className="divide-y divide-slate-800/80">
              {data.predictions.slice(0, SHOWN).map((p) => (
                <CallRow key={p.decisionId} call={p} now={now} />
              ))}
            </ul>
          )}
          <p className="text-xs text-slate-500">
            Measured on live prices for every call, filled on the exchange or not; before fees.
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
      label: 'Win rate',
      value: winRateText(line),
      hint: `${line.wins} won · ${line.losses} lost`,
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
            <th className="py-1 text-right font-normal">Won</th>
            <th className="py-1 text-right font-normal">Lost</th>
            <th className="py-1 text-right font-normal">Win rate</th>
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
      <span
        className="text-right text-xs text-slate-500"
        title={new Date(p.madeAt).toLocaleString()}
      >
        {formatAge(p.madeAt, now)}
      </span>
      <span className="col-start-2 col-end-4 text-xs text-slate-400">{outcomeLine(p)}</span>
      <span className="col-start-2 col-end-4 pt-1">
        <CallFeedbackButtons decisionId={p.decisionId} />
      </span>
    </li>
  )
}
