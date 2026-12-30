import { useNow } from '../hooks/useNow'
import { addDays, dayOf } from '../lib/dateFilter'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchDailyReview, runDailyReview } from '../api/insightsApi'
import { ApiError } from '../api/http'
import { pointsTone, signedPoints } from '../lib/scorecard'
import { SectionHeader } from './SectionHeader'

/** Query key of the newest morning report. */
const REVIEW_KEY = ['insights', 'daily-review'] as const

/**
 * "Morning report": the nightly review of yesterday's calls (wins, losses, points) and the
 * lessons the autopilot takes into today. The full report text is folded. "Review now" writes one
 * at once (one AI call) when none exists yet, for example on the first day.
 */
export function MorningReportCard() {
  const queryClient = useQueryClient()
  const now = useNow(60_000)
  const [showFull, setShowFull] = useState(false)
  const review = useQuery({
    queryKey: REVIEW_KEY,
    queryFn: () => fetchDailyReview(),
    refetchInterval: 10 * 60_000,
  })
  const run = useMutation({
    mutationFn: () => runDailyReview(),
    onSuccess: (r) => queryClient.setQueryData(REVIEW_KEY, r),
  })
  const r = review.data
  const net = r ? Number(r.netPoints) : null
  const reviewed = r
    ? new Date(`${r.reviewDate}T12:00:00Z`).toLocaleDateString('en-GB', {
        weekday: 'short',
        day: 'numeric',
        month: 'short',
      })
    : null
  const decided = r ? r.wins + r.losses : 0
  return (
    <section aria-label="Morning report" className="surface space-y-4 p-5">
      <SectionHeader
        icon="sun"
        title="Morning report"
        subtitle={
          reviewed && r?.reviewDate !== addDays(dayOf(now), -1)
            ? `Newest review: ${reviewed}. The next one is written overnight.`
            : `How yesterday went${reviewed ? ` · review of ${reviewed}` : ''}`
        }
      >
        {r && (
          <button
            type="button"
            aria-expanded={showFull}
            onClick={() => setShowFull(!showFull)}
            className="rounded-lg px-3 py-1 text-xs text-sky-300 ring-1 ring-slate-800 hover:bg-slate-800/60"
          >
            {showFull ? 'Hide full report' : 'Full report'}
          </button>
        )}
      </SectionHeader>
      {review.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {review.error && <p className="text-sm text-rose-300">Could not load the report.</p>}
      {review.isSuccess && !r && (
        <div className="flex flex-wrap items-center gap-3 text-sm text-slate-400">
          <p>No report yet. One is written every night from the day's calls.</p>
          <button
            type="button"
            disabled={run.isPending}
            onClick={() => run.mutate()}
            className="rounded-md border border-slate-600 px-3 py-1 text-slate-200 hover:border-slate-400 disabled:opacity-50"
          >
            {run.isPending ? 'Reviewing…' : 'Review now'}
          </button>
        </div>
      )}
      {run.error && (
        <p className="text-sm text-rose-300">
          {run.error instanceof ApiError && run.error.detail
            ? run.error.detail
            : 'Could not write the review now.'}
        </p>
      )}
      {r && (
        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
          <div className="space-y-3">
            <dl className="grid grid-cols-4 gap-2 text-center">
              <Stat label="Calls" value={`${r.calls}`} />
              <Stat label="Won" value={`${r.wins}`} tone="text-emerald-300" />
              <Stat label="Lost" value={`${r.losses}`} tone="text-rose-300" />
              <Stat
                label="Points"
                value={signedPoints(net).replace(' pts', '')}
                tone={pointsTone(net)}
              />
            </dl>
            {decided > 0 && (
              <div
                className="flex h-1.5 overflow-hidden rounded-full bg-slate-800"
                title={`${r.wins} won, ${r.losses} lost`}
              >
                <div className="bg-emerald-500" style={{ width: `${(r.wins / decided) * 100}%` }} />
                <div className="bg-rose-500" style={{ width: `${(r.losses / decided) * 100}%` }} />
              </div>
            )}
            {r.summary && <p className="text-sm leading-relaxed text-slate-300">{r.summary}</p>}
          </div>
          {r.lessons.length > 0 && (
            <div className="rounded-xl bg-sky-500/5 p-4 ring-1 ring-sky-500/15">
              <h3 className="text-xs font-medium tracking-wide text-sky-200 uppercase">
                Lessons for today{r.lessonsByAi ? ' (by the AI)' : ''}
              </h3>
              <ul className="mt-2 space-y-2 text-sm text-slate-200">
                {r.lessons.map((lesson) => (
                  <li key={lesson} className="flex gap-2">
                    <span aria-hidden="true" className="mt-0.5 text-sky-300">
                      ✓
                    </span>
                    <span>{lesson}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
          {showFull && (
            <pre className="rounded-lg bg-slate-950/60 p-3 text-xs whitespace-pre-wrap text-slate-300 lg:col-span-2">
              {r.report}
            </pre>
          )}
        </div>
      )}
    </section>
  )
}

/** One number of yesterday's scoreline. */
function Stat({
  label,
  value,
  tone = 'text-slate-100',
}: {
  label: string
  value: string
  tone?: string
}) {
  return (
    <div className="rounded-xl bg-slate-950/60 px-2 py-3 ring-1 ring-slate-800/80">
      <dt className="text-[11px] text-slate-400">{label}</dt>
      <dd className={`mt-0.5 text-xl font-semibold tabular-nums ${tone}`}>{value}</dd>
    </div>
  )
}
