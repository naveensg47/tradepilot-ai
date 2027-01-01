import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchNewsMove, NEWS_MOVE_KEY } from '../api/newsMoveApi'
import { fetchRangeTrial, RANGE_TRIAL_KEY } from '../api/rangeTrialApi'
import { fetchAdopted, fetchStrategyLive } from '../api/researchApi'
import { appTrialLines, datedLines, type TestLine } from '../lib/runningTests'
import { ADOPTED_KEY, LIVE_KEY } from '../lib/strategyKeys'

/**
 * "Tests running" on Home (ADR-0194): one line for each test, with how far it is and when the
 * answer comes. It never shows how a test is going: the dated ones are read once, at their end, and
 * the app's own trials have their results on their own page.
 *
 * @param now the time now
 */
export function RunningTestsCard({ now }: { now: number }) {
  const refetchInterval = 60_000
  const range = useQuery({ queryKey: RANGE_TRIAL_KEY, queryFn: fetchRangeTrial, refetchInterval })
  const news = useQuery({ queryKey: NEWS_MOVE_KEY, queryFn: fetchNewsMove, refetchInterval })
  const live = useQuery({ queryKey: LIVE_KEY, queryFn: fetchStrategyLive, refetchInterval })
  const adopted = useQuery({ queryKey: ADOPTED_KEY, queryFn: fetchAdopted, refetchInterval })
  const lines = [
    ...appTrialLines(
      { range: range.data, news: news.data, live: live.data, adopted: adopted.data },
      now,
    ),
    ...datedLines(now),
  ]
  const failed = [range, news, live, adopted].some((q) => q.isError && !q.data)
  return (
    <section aria-label="Tests running" className="surface home-panel p-4">
      <div>
        <h2 className="card-title">Tests running</h2>
      </div>
      <ul className="divide-y divide-slate-800/80 text-sm">
        {lines.map((line) => (
          <Row key={line.id} line={line} />
        ))}
      </ul>
      {failed && (
        <p className="mt-2 text-sm text-rose-300">Could not load all of the app’s own trials.</p>
      )}
      <p className="mt-3 text-xs text-slate-500">
        Tests with an answer date don’t change your trades. Their results stay closed until that
        date, because looking early can mislead.
      </p>
    </section>
  )
}

/** One test: its name and question, then how far it is and when the answer comes. */
function Row({ line }: { line: TestLine }) {
  return (
    <li className="flex flex-col gap-x-6 gap-y-1 py-2 sm:flex-row sm:items-baseline">
      <div className="min-w-0 sm:flex-1">
        {line.to ? (
          <Link to={line.to} className="font-medium text-slate-100 hover:underline">
            {line.name}
          </Link>
        ) : (
          <span className="font-medium text-slate-100">{line.name}</span>
        )}
        <p className="text-xs text-slate-400">{line.about}</p>
      </div>
      <p className="flex flex-wrap gap-x-3 tabular-nums sm:w-80 sm:shrink-0">
        <span className="text-slate-200">{line.progress}</span>
        <span className={`sm:ml-auto ${line.due ? 'text-amber-200' : 'text-slate-400'}`}>
          {line.answer}
        </span>
      </p>
    </li>
  )
}
