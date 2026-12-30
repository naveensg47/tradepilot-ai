import type { ReadyTrade } from '../api/insightsTypes'
import type { LivePrices } from '../hooks/useLivePrices'
import { formatPrice } from './format'

/** At most two decimals: a mark price has eight, which nobody can read. */
function roundedPoints(value: number): string {
  return String(Math.round(value * 100) / 100)
}

export interface PlanObservation {
  message: string
  distancePct?: number
  progress?: number
  warning?: boolean
  expired?: boolean
}

// A sampled quote is not watcher history. Rank only waiting plans with fresh quotes.
export function observePlan(t: ReadyTrade, live: LivePrices, now: number): PlanObservation {
  const expires = Date.parse(t.expiresAt)
  const armed = Date.parse(t.createdAt)
  if (expires <= now) return { message: 'Expired · awaiting update', expired: true }
  if (!Number.isFinite(expires) || !Number.isFinite(armed) || armed > now + 1000)
    return { message: 'Plan time uncertain' }
  const row = live.book[t.symbol]
  const q = row?.ticker
  if (
    !q ||
    q.symbol !== t.symbol ||
    row.delayMs == null ||
    live.connection !== 'open' ||
    live.status?.state !== 'CONNECTED'
  )
    return { message: 'Live quote unavailable' }
  const quotedAt = Date.parse(q.timestamp ?? '')
  const age = now - quotedAt
  if (q.stale || !Number.isFinite(age) || age < -1000 || age > 15000)
    return { message: 'Quote stale or time uncertain' }
  if (quotedAt < armed) return { message: 'Awaiting first quote after arming' }
  const price = Number(q.markPrice ?? q.lastPrice)
  const trigger = Number(t.triggerPrice)
  const stop = Number(t.stopPrice)
  const start = Number(t.context?.priceAtArming)
  const sense = t.context?.triggerSense
  if (
    ![price, trigger, stop, start].every((n) => Number.isFinite(n) && n > 0) ||
    !(sense === 'AT_OR_ABOVE' || sense === 'AT_OR_BELOW')
  )
    return { message: 'Distance unavailable' }
  const side = t.direction === 'LONG' ? 1 : -1
  if ((start - stop) * side > 0 && (price - stop) * side <= 0)
    return { message: 'Stop reached · verify status', warning: true }
  const sign = sense === 'AT_OR_ABOVE' ? 1 : -1
  const gap = (trigger - price) * sign
  if (gap <= 0) {
    const w = t.shadowWindow
    const boundary = Number(w?.boundary)
    const beyond =
      w?.headroom != null &&
      Number.isFinite(boundary) &&
      boundary > 0 &&
      (price - boundary) * side > 0
    return {
      message: beyond
        ? 'Level reached · beyond fixed-target estimate · verify status'
        : 'Level reached · verify status',
      warning: true,
    }
  }
  const initial = (trigger - start) * sign
  return {
    message: `${formatPrice(roundedPoints(gap))} pts away · ${q.markPrice == null ? 'Last' : 'Mark'} ${formatPrice(roundedPoints(price))} · ${Math.max(0, Math.floor(age / 1000))}s`,
    distancePct: (gap / trigger) * 100,
    progress: initial > 0 ? Math.max(0, Math.min(100, (1 - gap / initial) * 100)) : undefined,
  }
}
