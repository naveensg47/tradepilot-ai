import type { ReadyTrade } from '../api/insightsTypes'
import type { LivePrices } from '../hooks/useLivePrices'
import { planEconomics } from './planEconomics'
import { observePlan } from './planObservation'

/** Display-only stress scenario. No time-to-fill forecast or execution approval. */
export function prepareEntry(t: ReadyTrade, live: LivePrices, now: number) {
  const observation = observePlan(t, live, now)
  const c = t.context
  if (!c || observation.distancePct == null) return null
  const q = live.book[t.symbol]?.ticker
  const trigger = Number(t.triggerPrice)
  const remaining = (Date.parse(t.expiresAt) - now) / 60000
  const gap = (trigger * observation.distancePct) / 100
  const pace = gap / remaining
  if (!Number.isFinite(pace) || pace <= 0) return null
  const elapsed = (Date.parse(q?.timestamp ?? '') - Date.parse(t.createdAt)) / 60000
  const start = (trigger - Number(c.priceAtArming)) * (c.triggerSense === 'AT_OR_ABOVE' ? 1 : -1)
  const observed = elapsed > 0 && start > 0 ? (start - gap) / elapsed : null
  const movement = { pace, observed }
  const bid = Number(q?.bestBid),
    ask = Number(q?.bestAsk),
    boundary = Number(c.chaseBoundary)
  const side = t.direction === 'LONG' ? 1 : -1
  const initial = planEconomics(t, observation)
  if (
    !initial ||
    ![ask, bid, boundary].every((v) => Number.isFinite(v) && v > 0) ||
    ask < bid ||
    !['LONG', 'SHORT'].includes(t.direction) ||
    (boundary - trigger) * side < 0 ||
    (c.targetFloor != null && !c.targetFloor.trim())
  )
    return { ...movement, reason: 'Missing quote or plan inputs', score: null }
  const fill = trigger + side * (ask - bid)
  const shifted = planEconomics({ ...t, triggerPrice: String(fill) }, observation)
  const reason =
    (fill - boundary) * side > Number.EPSILON * trigger * 2
      ? 'Beyond chase limit'
      : !shifted
        ? 'Outside plan levels'
        : shifted.belowFloor
          ? 'Below target floor'
          : shifted.stressed <= 0
            ? 'Costs consume reward'
            : null
  return { ...movement, reason, score: reason ? null : (shifted?.stressed ?? null) }
}
