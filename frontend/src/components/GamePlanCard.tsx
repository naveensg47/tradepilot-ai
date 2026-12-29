import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchGamePlan, refreshGamePlan } from '../api/gamePlanApi'
import { ApiError } from '../api/http'
import { assetName } from '../lib/decisions'
import { formatPrice } from '../lib/format'
import {
  LEAN_CLASS,
  LEAN_HINT,
  LEAN_LABEL,
  madeLine,
  momentsLine,
  notYetLine,
} from '../lib/gamePlan'
import { SectionHeader } from './SectionHeader'

/** Query key of today's plan. */
const PLAN_KEY = ['insights', 'game-plan'] as const

/**
 * "Today's game plan" (ADR-0080): written by the AI before the London open. For each market the
 * way it leans, why, the key prices and what it will look for if price rises or falls, next to
 * today's big news times and market opens. "New plan" asks for a fresh one (one AI call, at most
 * every 30 minutes). It is a plan, not a promise: trades still need the market to confirm.
 */
export function GamePlanCard() {
  const queryClient = useQueryClient()
  const card = useQuery({
    queryKey: PLAN_KEY,
    queryFn: fetchGamePlan,
    refetchInterval: 5 * 60_000,
  })
  const refresh = useMutation({
    mutationFn: refreshGamePlan,
    onSuccess: (c) => queryClient.setQueryData(PLAN_KEY, c),
  })
  const c = card.data
  const plan = c?.plan
  return (
    <section aria-label="Today's game plan" className="surface space-y-4 p-5">
      <SectionHeader
        icon="map"
        title="Today's game plan"
        subtitle={c && plan ? madeLine(c) : 'What the AI will look for today'}
      >
        {c?.enabled && (
          <button
            type="button"
            disabled={refresh.isPending || c.nextRefreshAt != null}
            onClick={() => refresh.mutate()}
            className="rounded-lg px-3 py-1 text-xs text-sky-300 ring-1 ring-slate-800 hover:bg-slate-800/60 disabled:cursor-not-allowed disabled:opacity-50"
          >
            {refresh.isPending ? 'Writing…' : 'New plan'}
          </button>
        )}
      </SectionHeader>
      {card.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {card.error && <p className="text-sm text-rose-300">Could not load the game plan.</p>}
      {refresh.error && (
        <p className="text-sm text-rose-300">
          {refresh.error instanceof ApiError && refresh.error.detail
            ? refresh.error.detail
            : 'Could not write a new plan.'}
        </p>
      )}
      {c && !plan && <p className="text-sm text-slate-400">{notYetLine(c)}</p>}
      {plan && !plan.written && (
        <p className="text-sm text-amber-200">
          The AI could not write today&apos;s plan ({plan.unavailable}). The news times and opens
          below still hold.
        </p>
      )}
      {plan && plan.markets.length > 0 && (
        <div className="grid gap-4 md:grid-cols-2">
          {plan.markets.map((m) => (
            <article
              key={m.symbol}
              aria-label={`${assetName(m.symbol)} plan`}
              className="space-y-2 rounded-lg bg-slate-900/60 p-3 ring-1 ring-slate-800"
            >
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-semibold">{assetName(m.symbol)}</span>
                <span className={`rounded-full px-2 py-0.5 text-xs ${LEAN_CLASS[m.lean]}`}>
                  {LEAN_LABEL[m.lean]}
                </span>
                <span className="text-xs text-slate-400">{LEAN_HINT[m.lean]}</span>
              </div>
              {m.why && <p className="text-sm text-slate-200">{m.why}</p>}
              {m.levels.length > 0 && (
                <ul className="flex flex-wrap gap-1.5" aria-label="Key prices">
                  {m.levels.map((l) => (
                    <li
                      key={l.price + l.label}
                      className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-200"
                    >
                      <span className="font-medium tabular-nums">{formatPrice(l.price)}</span>{' '}
                      <span className="text-slate-400">{l.label}</span>
                    </li>
                  ))}
                </ul>
              )}
              {m.ifUp && (
                <p className="text-sm text-slate-300">
                  <span className="text-emerald-300">If it rises: </span>
                  {m.ifUp}
                </p>
              )}
              {m.ifDown && (
                <p className="text-sm text-slate-300">
                  <span className="text-rose-300">If it falls: </span>
                  {m.ifDown}
                </p>
              )}
            </article>
          ))}
        </div>
      )}
      {plan?.watch && (
        <p className="rounded bg-sky-500/10 p-2 text-sm text-sky-100">
          <span className="font-medium">Watch today: </span>
          {plan.watch}
        </p>
      )}
      {plan && (
        <dl className="grid gap-2 text-sm sm:grid-cols-2">
          <div>
            <dt className="text-xs text-slate-500">Big news today</dt>
            <dd className="text-slate-200">{momentsLine(plan.news)}</dd>
          </div>
          <div>
            <dt className="text-xs text-slate-500">Market opens</dt>
            <dd className="text-slate-200">{momentsLine(plan.opens)}</dd>
          </div>
        </dl>
      )}
      {plan && plan.skipped.length > 0 && (
        <p className="text-xs text-slate-500">
          Left out because the market is closed:{' '}
          {plan.skipped.map((s) => assetName(s.split(':')[0])).join(', ')}
        </p>
      )}
      <p className="text-xs text-slate-500">
        A plan, not a promise: the autopilot still waits for the market to confirm, and every safety
        check applies.
      </p>
    </section>
  )
}
