import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import type { DayReplay } from '../api/dayReplayTypes'
import { fetchDayReplay } from '../api/reportsApi'
import { clockText, seconds } from '../lib/dayReplay'
import { asOfInstant } from '../lib/replayLearning'

/**
 * "What was known at this moment" (R17, U09): freezes the replay at the clock and asks the server
 * for the day cut there, so later candles, later plans and every "if left to run" result are left
 * out. Useful for judging a decision fairly, with only what the AI could see then.
 */
export function AsOfSnapshot({ day, clock }: { day: DayReplay; clock: number }) {
  const [asOf, setAsOf] = useState<string | null>(null)
  const snapshot = useQuery({
    queryKey: ['reports', 'day-replay', day.symbol, day.date, 'as-of', asOf],
    queryFn: () => fetchDayReplay(day.symbol, day.date, asOf!),
    enabled: asOf != null,
    staleTime: 300_000,
  })
  const now = clockText(Math.floor(clock / 60) * 60, day.zone)

  return (
    <section
      aria-label="Known at this moment"
      className="rounded-lg border border-slate-800 bg-slate-900 p-3"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-semibold text-slate-200">Only what was known then</h2>
        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => setAsOf(asOfInstant(clock))}
            className="rounded-md border border-sky-600 px-3 py-1 text-xs text-sky-200 hover:bg-sky-600/20"
          >
            Freeze at {now}
          </button>
          {asOf != null && (
            <button
              type="button"
              onClick={() => setAsOf(null)}
              className="rounded-md border border-slate-700 px-3 py-1 text-xs text-slate-300 hover:bg-slate-800"
            >
              Close
            </button>
          )}
        </div>
      </div>
      {asOf == null && (
        <p className="mt-1 text-xs text-slate-400">
          Stop the replay at a moment and press Freeze to see the day as the AI saw it then, with no
          hindsight.
        </p>
      )}
      {snapshot.isFetching && <p className="mt-2 text-xs text-slate-400">Loading…</p>}
      {snapshot.isError && (
        <p className="mt-2 text-xs text-rose-300">
          {snapshot.error instanceof Error ? snapshot.error.message : 'Could not load that moment.'}
        </p>
      )}
      {asOf != null && snapshot.data && <Snapshot cut={snapshot.data} />}
    </section>
  )
}

/** The cut day: its note, the plans standing then and the trades so far. */
function Snapshot({ cut }: { cut: DayReplay }) {
  const lastCandle = cut.candles.length > 0 ? cut.candles[cut.candles.length - 1].time : null
  return (
    <div className="mt-2 space-y-2 text-sm">
      <p className="rounded-md bg-amber-500/10 px-2 py-1 text-xs text-amber-200">
        {cut.note ?? 'As of the moment you froze'}: later prices, plans and results are hidden.
        {lastCandle != null &&
          ` Last closed candle ${clockText(lastCandle, cut.zone)} (${cut.candles.length} candles).`}
      </p>
      {cut.plans.length === 0 ? (
        <p className="text-xs text-slate-400">The AI had drawn no plan yet.</p>
      ) : (
        <ul className="divide-y divide-slate-800">
          {cut.plans.map(({ plan }) => (
            <li key={plan.id} className="flex flex-wrap items-baseline gap-x-3 py-1">
              <span className={plan.direction === 'LONG' ? 'text-emerald-300' : 'text-rose-300'}>
                {plan.direction === 'LONG' ? 'Buy' : 'Sell'} at {plan.trigger}
              </span>
              <span className="text-xs text-slate-400">
                stop {plan.stop} · TP {plan.target1} · drawn{' '}
                {clockText(seconds(plan.createdAt), cut.zone)}
              </span>
              <span className="ml-auto text-xs text-slate-300">
                {plan.status === 'WAITING'
                  ? 'Still waiting then'
                  : plan.status.toLowerCase().replace(/_/g, ' ')}
              </span>
            </li>
          ))}
        </ul>
      )}
      <p className="text-xs text-slate-400">
        {cut.trades.length === 0
          ? 'No trade had been placed yet.'
          : `${cut.trades.length} trade${cut.trades.length === 1 ? '' : 's'} placed by then.`}
      </p>
    </div>
  )
}
