import type { DayReplay } from '../api/dayReplayTypes'

const states: Readonly<Record<string, string>> = {
  WAITING: 'Armed',
  FIRED: 'Confirmed',
  EXPIRED: 'Expired',
  STOPPED_OUT_FIRST: 'Invalidated',
  REPLACED: 'Replaced',
}

/** Keep plan confirmation separate from order outcome. Never link by price or timestamp. */
export function opportunityHistory(day: DayReplay) {
  const rows = day.plans
    .filter(({ plan: p }) => p.symbol === day.symbol)
    .map(({ plan: p, whatIf, whatIfR, shadow }) => {
      const linked = day.events.filter((e) => e.planId === p.id)
      const missed = linked.some((e) => e.kind === 'ENTRY_MISSED')
      const filled = linked.some((e) => e.kind === 'ENTRY')
      const state = Object.hasOwn(states, p.status) ? states[p.status] : 'Unknown'
      return { plan: p, state, missed, filled, linked, whatIf, whatIfR, shadow }
    })
  return rows.sort((a, b) => Date.parse(b.plan.createdAt) - Date.parse(a.plan.createdAt))
}
