import type { ReadyTrade } from '../api/insightsTypes'
import type { PlanObservation } from './planObservation'

/** Hypothetical fills at trigger. Fixed TP1 and stop. No inference about fill probability. */
export function planEconomics(t: ReadyTrade, observation: PlanObservation) {
  const context = t.context
  if (
    !context ||
    observation.distancePct == null ||
    !Number.isFinite(observation.distancePct) ||
    observation.distancePct <= 0 ||
    observation.warning ||
    observation.expired ||
    !context.costPoints?.trim()
  )
    return null
  const side = t.direction === 'LONG' ? 1 : -1
  const cost = Number(context.costPoints)
  const entry = Number(t.triggerPrice)
  const stop = Number(t.stopPrice)
  const target = Number(t.target1)
  const floor = context.targetFloor == null ? 0 : Number(context.targetFloor)
  if (
    ![entry, stop, target].every((x) => Number.isFinite(x) && x > 0) ||
    !Number.isFinite(cost) ||
    cost < 0 ||
    !Number.isFinite(floor) ||
    floor < 0
  )
    return null
  const reward = (target - entry) * side
  const risk = (entry - stop) * side
  if (risk <= 0 || reward <= 0) return null
  const stress = cost * 1.5
  const normal = (reward - cost) / (risk + cost)
  const stressed = (reward - stress) / (risk + stress)
  const margin = (reward - risk) / 2 - stress
  if (![normal, stressed, margin].every(Number.isFinite)) return null
  // Preserve equality at configured decimal thresholds after subtracting two prices.
  const tolerance = Number.EPSILON * Math.max(entry, target, stop) * 2
  return {
    normal,
    stressed: Math.abs(reward - stress) <= tolerance ? 0 : stressed,
    margin: Math.abs(margin) <= tolerance ? 0 : margin,
    belowFloor: reward + tolerance < floor,
  }
}
