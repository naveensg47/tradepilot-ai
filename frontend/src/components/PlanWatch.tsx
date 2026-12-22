import { observePlan, type PlanObservation } from '../lib/planObservation'
import type { ReadyTrade } from '../api/insightsTypes'
import type { LivePrices } from '../hooks/useLivePrices'
import { useNow } from '../hooks/useNow'
import { formatTimeLeft, formatPriceToTick } from '../lib/format'

const limits: Readonly<Record<string, string>> = {
  FIRST_TARGET: 'TP1 minimum',
  FINAL_RATIO: 'final reward/risk',
  STOP_WIDTH: 'stop width',
  NET_COST: 'net cost',
  CHASE: 'chase cutoff',
  PULLBACK_TRIGGER: 'pullback trigger',
  CONVICTION: 'AI conviction',
  NO_CONTEXT: 'missing style or volatility',
  UNKNOWN_COST: 'missing cost estimate',
  INVALID_LEVELS: 'invalid levels',
}
function limitName(limit: string) {
  return Object.hasOwn(limits, limit) ? limits[limit] : 'unknown limit'
}
function WindowNote({ trade: t }: { trade: ReadyTrade }) {
  const w = t.shadowWindow
  if (!w) return null
  const available =
    w.boundary != null &&
    w.headroom != null &&
    Number.isFinite(Number(w.headroom)) &&
    Number(w.headroom) >= 0 &&
    Number(w.boundary) > 0 &&
    Number.isFinite(Number(w.boundary))
  if (!available)
    return (
      <p className="text-xs text-amber-300">
        Fixed-target estimate unavailable · {limitName(w.limit)}
      </p>
    )
  return (
    <p className="text-xs text-slate-400">
      Fixed targets ·{' '}
      <span className="font-mono text-slate-200">
        {Number(w.headroom) === 0 ? 'No extension' : w.headroom + ' pts beyond trigger'}
      </span>{' '}
      · {limitName(w.limit)}
    </p>
  )
}

function sense(t: ReadyTrade) {
  return !t.context ? '' : t.context.triggerSense === 'AT_OR_ABOVE' ? '≥' : '≤'
}

export function PlanWatch({
  trade: t,
  live,
  tick,
}: {
  trade: ReadyTrade
  live: LivePrices
  tick?: string
}) {
  const now = useNow(1000)
  return <PlanSnapshot trade={t} tick={tick} now={now} observation={observePlan(t, live, now)} />
}
export function PlanSnapshot({
  trade: t,
  tick,
  now,
  observation: o,
}: {
  trade: ReadyTrade
  tick?: string
  now: number
  observation: PlanObservation
}) {
  if (o.expired) return <p className="text-amber-300">{o.message}</p>
  return (
    <div className="mt-3 tabular-nums">
      <div className="flex flex-wrap justify-between gap-1">
        <strong className="text-cyan-200">
          Trigger {sense(t)} {formatPriceToTick(t.triggerPrice, tick)}
        </strong>
        <span className="text-xs text-slate-400">Expires {formatTimeLeft(t.expiresAt, now)}</span>
      </div>
      <p className={`my-1 text-xs ${o.warning ? 'text-amber-300' : 'text-slate-300'}`}>
        {o.message}
      </p>
      {o.distancePct != null && (
        <div className="mb-2">
          <div className="flex justify-between gap-2 text-xs text-slate-400">
            <span>{o.progress != null ? 'On the way to the trigger' : 'Distance to trigger'}</span>
            <span className="font-mono text-cyan-200">
              {o.distancePct < 0.001 ? '<0.001' : o.distancePct.toFixed(3)}% away
            </span>
          </div>
          {o.progress != null && (
            <div
              className="mt-1 h-1 overflow-hidden rounded bg-slate-800"
              role="meter"
              aria-label="Progress from arming to trigger"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={o.progress}
            >
              <div className="h-full rounded bg-cyan-400" style={{ width: o.progress + '%' }} />
            </div>
          )}
        </div>
      )}
      <WindowNote trade={t} />
      <div className="mt-2 grid grid-cols-3 gap-2 rounded bg-slate-900 p-2 text-xs">
        {['Stop', 'TP1', 'Est. net R'].map((label, i) => (
          <div key={label}>
            <span className="block text-slate-400">{label}</span>
            <span className="font-mono">
              {
                [
                  formatPriceToTick(t.stopPrice, tick),
                  formatPriceToTick(t.target1, tick),
                  t.context?.netRiskReward ?? '—',
                ][i]
              }
            </span>
          </div>
        ))}
      </div>
    </div>
  )
}

export function PlanDetails({ trade: t }: { trade: ReadyTrade }) {
  const c = t.context
  if (!c) return null
  return (
    <details className="mt-2 text-xs leading-5 text-slate-400">
      <summary className="cursor-pointer text-cyan-300">
        Plan math · {t.setupType.replaceAll('_', ' ').toLowerCase()}
      </summary>
      <p>
        Armed at {c.priceAtArming} · Trigger {sense(t)} {t.triggerPrice} · Chase cutoff ≈{' '}
        {c.chaseBoundary ?? '—'}
      </p>
      <p>
        Round trip {c.costPoints ?? '—'} pts · TP1 cost floor {c.targetFloor ?? '—'} pts · Net to
        TP1 {c.netTargetPoints ?? '—'} pts
      </p>
      {t.shadowWindow && (
        <p>
          Fixed TP1 minimum {t.shadowWindow.firstMinimum ?? '—'} pts · Price boundary{' '}
          {t.shadowWindow.boundary ?? '—'} · {limitName(t.shadowWindow.limit)}. Shadow calculation
          only. Risk checks still apply.
        </p>
      )}
      <p>
        Estimated {c.netRiskReward ?? '—'} R at trigger. Uses configured costs on both outcomes.
        Actual fills and funding can differ.
      </p>
    </details>
  )
}
