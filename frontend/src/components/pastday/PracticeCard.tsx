import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchPractice } from '../../api/pastDayApi'
import type { PastDayMarket } from '../../api/pastDayTypes'
import { dayMoney } from '../../lib/pastDay'
import {
  lastDays,
  practiceKey,
  practicePath,
  starsText,
  streakText,
  todaysRound,
} from '../../lib/practice'

/**
 * "Morning practice" on an account's home (ADR-0205): today's hidden day, the row of days and the
 * last week's stars. Reading it loads no prices and asks no AI.
 */
export function PracticeCard({ account }: { account: PastDayMarket['account'] }) {
  const practice = useQuery({
    queryKey: practiceKey(account),
    queryFn: () => fetchPractice(account),
  })
  const p = practice.data
  const round = p && todaysRound(p)
  const done = round?.stars != null
  return (
    <section aria-label="Morning practice" className="surface p-4">
      <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-3">
        <div className="min-w-0 flex-1 basis-64">
          <h2 className="card-title">Morning practice</h2>
          <p className="mt-1 text-sm text-slate-300">
            {done
              ? `Done for today: ${dayMoney(round.money ?? 0, round.currency ?? 'USD')}. A new day waits tomorrow.`
              : 'Trade one hidden past day against your strategies. About 10 minutes, no real order.'}
          </p>
          {p && <p className="mt-1 text-xs text-slate-400">{streakText(p)}</p>}
          {practice.isError && !p && (
            <p className="mt-1 text-sm text-rose-300">Could not load your practice.</p>
          )}
        </div>
        {p && (
          <ol aria-label="Last seven days" className="flex gap-1.5">
            {lastDays(p).map((d) => (
              <li
                key={d.on}
                aria-current={d.on === p.today ? 'date' : undefined}
                className={`w-10 rounded-md py-1 text-center text-[0.65rem] ${
                  d.on === p.today ? 'bg-slate-800 text-white' : 'text-slate-400'
                }`}
              >
                {d.name}
                <span
                  role="img"
                  aria-label={d.stars === null ? 'no round' : `${d.stars} of 3 stars`}
                  className={`block ${d.stars === null ? 'text-slate-600' : 'text-amber-300'}`}
                >
                  {d.stars === null ? '–' : starsText(d.stars)}
                </span>
              </li>
            ))}
          </ol>
        )}
        {p && !done && (
          <Link
            to={practicePath(account)}
            className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500"
          >
            {round ? 'Play today’s day' : 'Start'}
          </Link>
        )}
      </div>
    </section>
  )
}
