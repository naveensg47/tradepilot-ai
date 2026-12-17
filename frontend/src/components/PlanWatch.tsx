import type { ReadyTrade } from '../api/insightsTypes'
import type { LivePrices } from '../hooks/useLivePrices'
import { useNow } from '../hooks/useNow'
import { formatTimeLeft, formatPriceToTick } from '../lib/format'

function sense(t: ReadyTrade) {
  return !t.context ? '' : t.context.triggerSense === 'AT_OR_ABOVE' ? '≥' : '≤'
}

// A sampled quote can explain proximity, never the watcher's event history.
function describe(t: ReadyTrade, live: LivePrices, now: number) {
  const row = live.book[t.symbol]
  const quote = row?.ticker
  if (
    !quote ||
    row.delayMs == null ||
    live.connection !== 'open' ||
    live.status?.state !== 'CONNECTED'
  )
    return 'Live quote unavailable'
  const age = now - Date.parse(quote.timestamp ?? '')
  if (quote.stale || !Number.isFinite(age) || age < -1000 || age > 15000)
    return 'Quote stale or time uncertain'
  const p = Number(quote.markPrice ?? quote.lastPrice)
  if (!Number.isFinite(p) || p <= 0 || !t.context) return 'Distance unavailable'
  const gap = (Number(t.triggerPrice) - p) * (t.context.triggerSense === 'AT_OR_ABOVE' ? 1 : -1)
  const side = t.direction === 'LONG' ? 1 : -1
  const stop = Number(t.stopPrice)
  if ((Number(t.context.priceAtArming) - stop) * side > 0 && (p - stop) * side <= 0)
    return 'Stop reached · verify status'
  if (gap <= 0) return 'Level reached · verify status'
  return `${Number(gap.toPrecision(6))} pts away · ${quote.markPrice == null ? 'Last' : 'Mark'} ${p} · ${Math.max(0, Math.floor(age / 1000))}s`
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
  if (Date.parse(t.expiresAt) <= now)
    return <p className="text-amber-300">Expired · awaiting update</p>
  return (
    <div className="mt-3 tabular-nums">
      <div className="flex flex-wrap justify-between gap-1">
        <strong className="text-cyan-200">
          Trigger {sense(t)} {formatPriceToTick(t.triggerPrice, tick)}
        </strong>
        <span className="text-xs text-slate-400">Expires {formatTimeLeft(t.expiresAt, now)}</span>
      </div>
      <p className="my-1 text-xs text-slate-300">{describe(t, live, now)}</p>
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
        Plan math · {t.setupType.replaceAll('_', ' ')}
      </summary>
      <p>
        Armed at {c.priceAtArming} · Trigger {sense(t)} {t.triggerPrice} · Chase cutoff ≈{' '}
        {c.chaseBoundary ?? '—'}
      </p>
      <p>
        Round trip {c.costPoints ?? '—'} pts · TP1 cost floor {c.targetFloor ?? '—'} pts · Net to
        TP1 {c.netTargetPoints ?? '—'} pts
      </p>
      <p>
        Estimated {c.netRiskReward ?? '—'} R at trigger. Uses configured costs on both outcomes.
        Actual fills and funding can differ.
      </p>
    </details>
  )
}
