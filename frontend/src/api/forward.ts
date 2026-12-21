import { getAuthJson } from './http'
type Mean = number | null
export interface AdaptiveTrial {
  pairs: number
  changed: number
  original: number
  filtered: number
  stressedOriginal: number
  stressedFiltered: number
  originalDrawdown: number
  filteredDrawdown: number
  originalStressDrawdown: number
  filteredStressDrawdown: number
}
export interface AdaptiveReview {
  supply: {
    picks: number
    directional: number
    watched: number
    candidates: number
    thin: number
    floor: number
    maximum: number
    reasons: Record<string, number>
  }
  cutoff: number
  prior: number
  expectedPrior: number
  expectedRecent: number
  rules: {
    regime: string
    route: string
    fills: number
    net: number
    stress: number
    pause: boolean
    laterFills: number
    laterNet: number
    laterStress: number
  }[]
  recent: AdaptiveTrial
  hourly: AdaptiveTrial
  paper: {
    matched: number
    retained: number
    originalR: Mean
    filteredR: Mean
    originalStressR: Mean
    filteredStressR: Mean
  }
  blockers: string[]
}

export interface Forecast {
  conviction?: number | null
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
export interface AiStudy {
  bands: {
    rating: number
    count: number
    positive: number
    mean: number
    stressed: number
    delta: number
  }[]
  states: Record<string, number>
  comparable: number
  passedWins: number
  avoidedLosses: number
  immediate: Mean
  delayed: Mean
  immediateStress: Mean
  delayedStress: Mean
}
export interface ReviewPeriod {
  samples: number
  wins: number
  mean: Mean
  stressed: Mean
}
export interface ForwardReport {
  adaptive?: AdaptiveReview
  shadow?: ShadowReview
  rolling?: {
    start: number
    split: number
    end: number
    expected: number
    priorResolved: number
    recentResolved: number
    comparisons: {
      role: string
      regime: string
      prior: ReviewPeriod
      recent: ReviewPeriod
      state: 'SPARSE' | 'DECLINING' | 'NO_DECLINE'
    }[]
  }
  timing?: {
    route: string
    mode: string
    result: string
    samples: number
    paperClosed: number
    paperR: Mean
    exchangeClosed: number
    realized: Mean
    decisionCheck: Mean
    checkFillP95: Mean
    decisionFill: Mean
  }[]

  paths?: {
    verdict: string
    route: string
    mode: string
    checks: number
    allowed: number
    opened: number
    closed: number
  }[]
  health?: EvidenceHealth
  symbol: string
  days: number
  asOf: number
  minPairs: number
  minChanges: number
  recent: {
    decisionId: number | null
    forecast: Forecast
    outcome: {
      recheck?: {
        state: string
        slots: number
        result: { net: number; stressed: number } | null
      } | null
      gap: boolean
      failed: boolean | null
      watchConfirmed: boolean | null
    } | null
  }[]
  groups: {
    study?: AiStudy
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

export interface Selection {
  version: number
  entry: number
  expires: number
  regime: string
  high: number
  low: number
  target: number
  choice: string
  side: number
  ranked: {
    role: string
    side: number
    samples: number
    stressedMean: Mean
    room: Mean
    reason: string
  }[]
}

export interface ShadowReview {
  version: number
  queue: Selection[]
  recent: { selection: Selection; state: string; baseline: Mean; net: Mean; stressed: Mean }[]
  legacy: number
  pending: number
  gaps: number
  missedSlots: number
  trials: {
    attribution?: { routes: SelectionGroup[]; alternatives: SelectionGroup[] }
    period: string
    pairs: number
    changes: number
    fills: number
    champion: number
    challenger: number
    stressedChampion: number
    stressedChallenger: number
    baseDrawdown: number
    drawdown: number
    status: string
  }[]
  paper: {
    eligible: number
    matched: number
    baselineR: Mean
    filteredR: Mean
    stressedFilteredR: Mean
  }
  recommendation: string
}

export interface SelectionGroup {
  choice: string
  reference: string
  reason: string
  slots: number
  observations: number
  unavailable: number
  better: number
  worse: number
  skippedWins: number
  avoidedLosses: number
  netDelta: number
  stressedDelta: number
}
