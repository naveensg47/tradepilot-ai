import { useQuery } from '@tanstack/react-query'
import type { Venue } from '../api/venueApi'
import { fetchFunnel } from '../api/reportsApi'
import type { FunnelCount, OpportunityFunnel, ReportPeriod } from '../api/reportsTypes'
import { RESULT_LABELS } from '../lib/venue'
import { biggestDrop, formatPct, keptFromPrevious, labelOf } from '../lib/opportunity'

/**
 * Reports › From idea to profit (ADR-0063): how many AI reads became ideas, triggers, orders,
 * fills and wins, and why the rest stopped.
 */
export function OpportunityFunnelSection({
  period,
  venue,
}: {
  period: ReportPeriod
  venue?: Venue
}) {
  const funnel = useQuery({
    queryKey: ['reports', 'funnel', period, venue],
    queryFn: () => fetchFunnel(period, venue),
    refetchInterval: 60_000,
  })
  return (
    <section
      aria-label="From idea to profit"
      className="space-y-4 rounded-lg border border-slate-800 bg-slate-900 p-4"
    >
      <div>
        <h2 className="text-lg font-semibold">🪜 From idea to profit</h2>
        <p className="text-sm text-slate-400">
          Each step counts what got through. The biggest drop is where trades are being lost.
          Orders, fills and profits are{' '}
          {venue ? RESULT_LABELS[venue].toLowerCase() : 'from the account in use'} only; the steps
          before them count both accounts.
        </p>
      </div>
      {funnel.isPending && <p className="text-slate-400">Loading…</p>}
      {funnel.error && <p className="text-rose-300">Could not load the funnel.</p>}
      {funnel.data && <FunnelBody funnel={funnel.data} />}
    </section>
  )
}

/** Bars, the biggest drop and the reasons. */
function FunnelBody({ funnel }: { funnel: OpportunityFunnel }) {
  const max = Math.max(1, ...funnel.steps.map((s) => s.total))
  const drop = biggestDrop(funnel.steps)
  return (
    <div className="space-y-4">
      <ol className="space-y-1.5">
        {funnel.steps.map((s, i) => {
          // A read can write several ideas, so a share over 100% says nothing; leave it out.
          const kept = keptFromPrevious(funnel.steps, i)
          return (
            <li key={s.key} className="grid grid-cols-[11rem_1fr_5rem] items-center gap-3 text-sm">
              <span className={s.key === drop?.key ? 'text-amber-200' : 'text-slate-300'}>
                {s.label}
              </span>
              <span className="h-3 rounded bg-slate-800">
                <span
                  className="block h-3 rounded bg-sky-500/70"
                  style={{ width: `${(s.total / max) * 100}%` }}
                />
              </span>
              <span className="text-right">
                {s.total}
                {kept !== null && kept <= 100 && (
                  <span className="ml-1 text-xs text-slate-500">{formatPct(kept)}</span>
                )}
              </span>
            </li>
          )
        })}
      </ol>
      {drop && (
        <p className="text-sm text-amber-200">
          Most are lost before “{drop.label}”. Look there first.
        </p>
      )}
      <div className="grid gap-4 md:grid-cols-2">
        <Reasons title="How the AI's ideas ended" counts={funnel.ideaEnds} />
        <Reasons title="Reached the trigger, but not entered" counts={funnel.firedButSkipped} />
        <Reasons title="Why reads gave no trade" counts={funnel.readSkips} />
        <Reasons title="What the safety checks blocked" counts={funnel.vetoes} />
      </div>
    </div>
  )
}

/** A short list of reasons with counts; hidden when empty. */
function Reasons({ title, counts }: { title: string; counts: FunnelCount[] }) {
  if (counts.length === 0) return null
  return (
    <div>
      <h3 className="mb-1 text-sm font-semibold text-slate-300">{title}</h3>
      <ul className="space-y-0.5 text-sm">
        {counts.map((c) => (
          <li key={c.key} className="flex justify-between gap-3">
            <span className="text-slate-300">{labelOf(c.key)}</span>
            <span className="text-slate-500">{c.count}</span>
          </li>
        ))}
      </ul>
    </div>
  )
}
