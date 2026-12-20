import { getAuthJson } from './http'
type Mean = number | null
export interface Forecast {
  entry: number
  session: string
  regime: string
  ai: Mean
  sweep: number
  breakout: number
  watch: number
  fragile: boolean
  up: Mean
  down: Mean
  friction: number
  target: number
}
export interface EvidenceHealth {
  lastCapture: number | null
  lastBarClose: number | null
  lastVerdict: number | null
  marketClosed: number
  noSource: number
  otherAbsent: number
  maturing: number
  retryWindow: number
  overdue: number
}
export interface ForwardReport {
  health?: EvidenceHealth
  symbol: string
  days: number
  asOf: number
  minPairs: number
  minChanges: number
  recent: {
    decisionId: number | null
    forecast: Forecast
    outcome: { gap: boolean; failed: boolean | null; watchConfirmed: boolean | null } | null
  }[]
  groups: {
    dimension: string
    label: string
    captured: number
    pending: number
    gaps: number
    paired: number
    audit?: Audit
    watched: number
    confirmed: number
    watchScored: number
    fragile: number
    failedFragile: number
    firm: number
    failedFirm: number
    qualified: number
    below: number
    qualifiedMean: Mean
    belowMean: Mean
    roles: {
      name: string
      fills: number
      changes: number
      mean: Mean
      stressed: Mean
      drawdown: number
      stressedDrawdown: number
      review: string
    }[]
  }[]
  account: {
    accepted: number
    rejected: number
    missed: number
    paperExpired: number
    closed: number
    paperR: Mean
    netR: Mean
    stressedR: Mean
    plansExpired: number
    invalidated: number
  }
}
export function fetchForward(symbol: string, days: number) {
  return getAuthJson<ForwardReport>(
    `/api/v1/reports/forward?symbol=${encodeURIComponent(symbol)}&days=${days}`,
  )
}

export interface Audit {
  lastEntry: number | null
  missingSlots: number | null
  overdue: number
  absent: number
  declines: number
  directional: number
  comparisons: {
    kind: string
    count: number
    profitableTechnical: number
    losingTechnical: number
    technicalMean: number
    aiMean: number
    delta: number
    stressedDelta: number
  }[]
}
