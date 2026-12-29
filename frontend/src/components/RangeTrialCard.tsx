import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchRangeTrial, setRangeTrial } from '../api/rangeTrialApi'
import type { RangeTrial } from '../api/rangeTrialTypes'
import { assetName } from '../lib/decisions'
import { formatSignedUsd } from '../lib/money'

/** Query key of the sideways trial. */
const RANGE_TRIAL_KEY = ['autopilot', 'range-trial'] as const

/**
 * The sideways trial on the Trades page (ADR-0146): one switch to park it, its own results and what
 * makes it stop. The trades themselves are in the list above, named "Sideways trial".
 */
export function RangeTrialCard() {
  const queryClient = useQueryClient()
  const trial = useQuery({
    queryKey: RANGE_TRIAL_KEY,
    queryFn: fetchRangeTrial,
    refetchInterval: 60_000,
  })
  const save = useMutation({
    mutationFn: setRangeTrial,
    onSuccess: (data) => queryClient.setQueryData(RANGE_TRIAL_KEY, data),
  })
  const view = trial.data
  return (
    <section aria-label="Sideways trial" className="surface space-y-4 p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">
          Sideways trial
          <span className="ml-2 text-sm font-normal text-slate-400">
            testnet only, smallest size
          </span>
        </h2>
        {view && (
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              role="switch"
              checked={view.enabled}
              disabled={save.isPending}
              onChange={(e) => save.mutate(e.target.checked)}
            />
            Start new ones
          </label>
        )}
      </div>
      <p className="text-sm text-slate-400">
        When a market moves sideways and the price stretches toward the edge of its 4-day range,
        this trades the move back. Each trade ends at its target, its stop or after 24 hours. One
        runs at a time. It closes early when a strategy or the AI has a trade ready on that market.
      </p>
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          Could not save. Try again.
        </p>
      )}
      {trial.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {trial.error && <p className="text-sm text-rose-300">Could not load the sideways trial.</p>}
      {view && <TrialResults view={view} />}
      {view && !view.enabled && (
        <p className="text-sm text-slate-300">
          {view.parkedItself
            ? `It parked itself after losing ${view.parkAtR} times what one trade risks. Switch it on to try again.`
            : 'Parked. A trade that is already running keeps its stop, target and time limit.'}
        </p>
      )}
      {view?.enabled && (
        <ul className="divide-y divide-slate-800">
          {view.markets.map((m) => (
            <li
              key={m.symbol}
              className="flex flex-wrap items-baseline gap-x-4 gap-y-1 py-2 text-sm"
            >
              <span className="font-medium">{assetName(m.symbol)}</span>
              <span className="text-slate-400">
                {m.note ?? 'First check at the next quarter of an hour.'}
              </span>
            </li>
          ))}
        </ul>
      )}
      <details className="text-sm text-slate-400">
        <summary className="cursor-pointer">How did it do on past prices?</summary>
        <p className="mt-2">
          It about broke even after costs: 52 in 100 of 270 Bitcoin trades won in 3 years, and 53 in
          100 of 75 gold trades in 8 months. No sideways rule we tested made reliable money, so this
          is a trial, not a proven strategy. Expect about three trades a week. A few good ones can
          be luck.
        </p>
      </details>
    </section>
  )
}

/** The trial's results so far, and when to decide about it. */
function TrialResults({ view }: { view: RangeTrial }) {
  const running = view.open > 0 ? ' One is running now.' : ''
  if (view.closed === 0) {
    return (
      <p className="text-sm text-slate-300">
        No closed trades yet.{running} It parks itself after losing {view.parkAtR} times what one
        trade risks. Decide after {view.reviewAfter} trades.
      </p>
    )
  }
  const size = Math.abs(view.resultR).toFixed(1)
  const total =
    size === '0.0'
      ? 'about break-even'
      : `${view.resultR > 0 ? 'a gain' : 'a loss'} of ${size} times what one trade risks`
  return (
    <div className="space-y-1 text-sm">
      <p className="text-slate-200 tabular-nums">
        {view.won} of {view.closed} {view.closed === 1 ? 'trade' : 'trades'} won · {total} (
        {formatSignedUsd(view.money)}).{running}
      </p>
      <p className="text-slate-400">
        {view.closed >= view.reviewAfter
          ? 'Time to decide: keep it only if it made money after fees.'
          : `Decide after ${view.reviewAfter} trades. It parks itself after losing ${view.parkAtR} times what one trade risks.`}
      </p>
    </div>
  )
}
