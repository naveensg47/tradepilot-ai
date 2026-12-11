import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchDailyReview, runDailyReview } from '../api/insightsApi'
import { ApiError } from '../api/http'
import { pointsTone, signedPoints } from '../lib/scorecard'

/** Query key of the newest morning report. */
const REVIEW_KEY = ['insights', 'daily-review'] as const

/**
 * "Morning report": the nightly review of yesterday's calls (wins, losses, points) and the
 * lessons the autopilot takes into today. The full report text is folded. "Review now" writes one
 * at once (one AI call) when none exists yet, for example on the first day.
 */
export function MorningReportCard() {
  const queryClient = useQueryClient()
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
  return (
    <section
      aria-label="Morning report"
      className="space-y-3 rounded-xl border border-slate-800 bg-slate-900/60 p-4"
    >
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-lg font-semibold">Morning report</h2>
        {r && (
          <span className="text-xs text-slate-400">
            Review of{' '}
            {new Date(`${r.reviewDate}T12:00:00Z`).toLocaleDateString('en-GB', {
              weekday: 'short',
              day: 'numeric',
              month: 'short',
            })}
          </span>
        )}
      </div>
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
        <>
          <p className="text-sm">
            <span className="font-semibold">
              {r.calls} call{r.calls === 1 ? '' : 's'}
            </span>{' '}
            · <span className="text-emerald-300">{r.wins} won</span> ·{' '}
            <span className="text-rose-300">{r.losses} lost</span> ·{' '}
            <span className={`font-semibold ${pointsTone(net)}`}>{signedPoints(net)}</span>
          </p>
          {r.summary && <p className="text-sm text-slate-300">{r.summary}</p>}
          {r.lessons.length > 0 && (
            <div>
              <h3 className="text-xs font-medium text-slate-400">
                Lessons for today{r.lessonsByAi ? ' (by the AI)' : ''}
              </h3>
              <ul className="mt-1 list-disc space-y-0.5 pl-5 text-sm text-slate-200">
                {r.lessons.map((lesson) => (
                  <li key={lesson}>{lesson}</li>
                ))}
              </ul>
            </div>
          )}
          <button
            type="button"
            aria-expanded={showFull}
            onClick={() => setShowFull(!showFull)}
            className="text-xs text-sky-300 hover:underline"
          >
            {showFull ? 'Hide full report' : 'Full report'}
          </button>
          {showFull && (
            <pre className="rounded-lg bg-slate-950/60 p-3 text-xs whitespace-pre-wrap text-slate-300">
              {r.report}
            </pre>
          )}
        </>
      )}
    </section>
  )
}
