/** One key price of a market's plan (ADR-0080). */
export interface GamePlanLevel {
  /** Decimal string, like every price the API sends. */
  price: string
  label: string
}

/** One market's plan. */
export interface GamePlanMarket {
  symbol: string
  lean: 'UP' | 'DOWN' | 'WAIT'
  why: string | null
  levels: GamePlanLevel[]
  ifUp: string | null
  ifDown: string | null
}

/** A named moment of the day: a news release or a market open. */
export interface GamePlanMoment {
  name: string
  at: string
}

/** Today's plan. */
export interface GamePlan {
  day: string
  madeAt: string
  written: boolean
  unavailable: string | null
  watch: string | null
  markets: GamePlanMarket[]
  news: GamePlanMoment[]
  opens: GamePlanMoment[]
  skipped: string[]
}

/** GET /api/v1/game-plan and POST /api/v1/game-plan/refresh. */
export interface GamePlanCard {
  enabled: boolean
  /** "07:00" in {@link planZone}. */
  planTime: string
  planZone: string
  /** When a new plan may be asked for; null for now. */
  nextRefreshAt: string | null
  /** Null before today's plan is made. */
  plan: GamePlan | null
}
