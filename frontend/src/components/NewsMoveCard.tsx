import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchNewsMove, setNewsMove } from '../api/newsMoveApi'
import type { NewsMove, NewsMoveReading } from '../api/newsMoveTypes'
import { formatWhen } from '../lib/format'
import { formatSignedUsd } from '../lib/money'

/** Query key of the news trades. */
const NEWS_MOVE_KEY = ['autopilot', 'news-move'] as const

/**
 * News trades on the News page (ADR-0168): one switch, their own results and what happened at the
 * newest releases, also when nothing was traded.
 *
 * @param now the time now, for the dates
 */
export function NewsMoveCard({ now }: { now: number }) {
  const queryClient = useQueryClient()
  const trades = useQuery({
    queryKey: NEWS_MOVE_KEY,
    queryFn: fetchNewsMove,
    refetchInterval: 60_000,
  })
  const save = useMutation({
    mutationFn: setNewsMove,
    onSuccess: (data) => queryClient.setQueryData(NEWS_MOVE_KEY, data),
  })
  const view = trades.data
  return (
    <section aria-label="Trade the news" className="surface space-y-4 p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">
          Trade the news
          <span className="ml-2 text-sm font-normal text-slate-400">gold, testnet only</span>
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
            Trade big news
          </label>
        )}
      </div>
      <p className="text-sm text-slate-400">
        5 seconds after Fed, inflation or jobs news, this goes with gold’s first move if it is 0.1%
        or more. It risks at most 1%, with stop and target 0.8% away, and ends after 2 hours at the
        latest. All other new trades still wait until the news is over.
      </p>
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          Could not save. Try again.
        </p>
      )}
      {trades.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {trades.error && <p className="text-sm text-rose-300">Could not load the news trades.</p>}
      {view && <Results view={view} />}
      {view && view.readings.length > 0 && (
        <ul className="divide-y divide-slate-800" aria-label="Latest releases">
          {view.readings.map((r) => (
            <ReadingRow key={r.releasedAt} reading={r} now={now} />
          ))}
        </ul>
      )}
      <details className="text-sm text-slate-400">
        <summary className="cursor-pointer">How did it do on past news?</summary>
        <p className="mt-2">
          On 158 releases from 2022 to 2026 it would have made 53 trades and won 36, about 0.22% of
          the price each after fees. That is a small number, and it depends on speed: a few seconds
          later most of the gain was gone. The same rule lost on Bitcoin. Entering a minute before
          the news lost or broke even, and so did waiting for a fake first move to turn around.
        </p>
      </details>
    </section>
  )
}

/** The results so far, or why nothing starts. */
function Results({ view }: { view: NewsMove }) {
  const off = view.parkedItself
    ? `Switched itself off after losing ${view.parkAtR} times what one trade risks. Switch it on to try again.`
    : 'Off. No trade starts on big news.'
  const size = Math.abs(view.resultR).toFixed(1)
  const total =
    size === '0.0'
      ? 'about break-even'
      : `${view.resultR > 0 ? 'a gain' : 'a loss'} of ${size} times what one trade risks`
  return (
    <div className="space-y-1 text-sm">
      {!view.enabled && <p className="text-amber-200">{off}</p>}
      <p className="text-slate-200 tabular-nums">
        {view.closed === 0
          ? 'No closed trades yet.'
          : `${view.won} of ${view.closed} ${view.closed === 1 ? 'trade' : 'trades'} won · ${total} (${formatSignedUsd(view.money)}).`}
      </p>
      <p className="text-slate-400">
        {view.closed >= view.reviewAfter
          ? 'Time to decide: keep it only if it made money after fees.'
          : `Decide after ${view.reviewAfter} trades. It switches itself off after losing ${view.parkAtR} times what one trade risks.`}
      </p>
    </div>
  )
}

/** One release: when, what, gold's first move and what was done. */
function ReadingRow({ reading: r, now }: { reading: NewsMoveReading; now: number }) {
  return (
    <li className="py-2 text-sm">
      <p className="flex flex-wrap items-baseline gap-x-3">
        <span className="font-medium text-slate-100">{r.label}</span>
        {r.movePct !== null && (
          <span className={`tabular-nums ${r.movePct >= 0 ? 'text-emerald-300' : 'text-rose-300'}`}>
            {r.movePct > 0 ? '+' : ''}
            {r.movePct.toFixed(2)}% in 5 seconds
          </span>
        )}
        <span className="text-slate-400 sm:ml-auto">{formatWhen(r.releasedAt, now)}</span>
      </p>
      <p className="text-slate-400">{r.note}</p>
    </li>
  )
}
