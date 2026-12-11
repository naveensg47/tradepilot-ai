import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchScorecard } from '../api/insightsApi'
import { RESULT_LABELS, RESULT_TONES, callLine, lineHeadline, outcomeLine } from '../lib/scorecard'

/** Periods the trader can pick, in days. */
const PERIODS = [1, 7, 30] as const

/** Calls listed under the totals. */
const SHOWN = 15

/**
 * "Your calls" (ADR-0036): every prediction the autopilot made in the period, what it said (side,
 * entry, stop, TP1 to TP3) and what the market then did, with win rate and points per market. It
 * scores the predictions themselves, filled on the exchange or not, before fees.
 */
export function ScorecardCard() {
  const [days, setDays] = useState<number>(7)
  const card = useQuery({
    queryKey: ['insights', 'scorecard', days],
    queryFn: () => fetchScorecard(days),
    refetchInterval: 60_000,
  })
  const data = card.data
  const [all, ...markets] = data?.lines ?? []
  return (
    <section
      aria-label="Your calls"
      className="space-y-3 rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-lg font-semibold">Calls and results</h2>
        <div role="group" aria-label="Period" className="flex gap-1 text-sm">
          {PERIODS.map((p) => (
            <button
              key={p}
              type="button"
              aria-pressed={days === p}
              onClick={() => setDays(p)}
              className={`rounded px-2 py-0.5 ${days === p ? 'bg-sky-600 text-white' : 'bg-slate-800 text-slate-300'}`}
            >
              {p === 1 ? 'Today' : `${p} days`}
            </button>
          ))}
        </div>
      </div>
      {card.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {card.error && <p className="text-sm text-rose-300">Could not load the calls.</p>}
      {data && all && (
        <>
          <p className="font-medium">{lineHeadline(all)}</p>
          {markets.length > 0 && (
            <ul className="space-y-0.5 text-sm text-slate-300">
              {markets.map((line) => (
                <li key={line.symbol}>
                  {lineHeadline(line)} · TP1 {line.tp1Hits} · TP2 {line.tp2Hits} · TP3{' '}
                  {line.tp3Hits}
                </li>
              ))}
            </ul>
          )}
          <p className="text-xs text-slate-500">
            Measured on live prices for every call, filled on the exchange or not; before fees.
          </p>
          <ul className="divide-y divide-slate-800">
            {data.predictions.slice(0, SHOWN).map((p) => (
              <li key={p.decisionId} className="py-2 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span>{callLine(p)}</span>
                  <span className={`rounded px-1.5 py-0.5 text-xs ${RESULT_TONES[p.result]}`}>
                    {RESULT_LABELS[p.result]}
                  </span>
                </div>
                <p className="text-slate-400">
                  {new Date(p.madeAt).toLocaleString()} · {outcomeLine(p)}
                </p>
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  )
}
