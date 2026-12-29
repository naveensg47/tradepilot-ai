/** How the AI's second looks before entering turned out (ADR-0134). Points are after costs. */
export interface SecondLooks {
  enabled: boolean
  days: number
  markets: SecondLookMarket[]
  skipped: SkippedTrade[]
}

/** One market's looks. */
export interface SecondLookMarket {
  symbol: string
  entered: SecondLookGroup
  skipped: SecondLookGroup
  /** Entered as planned because the AI gave no answer in time. */
  unanswered: number
  averageWaitSeconds: string
}

/** Trades with the same verdict; the ones not decided yet are total minus the other counts. */
export interface SecondLookGroup {
  total: number
  won: number
  lost: number
  ranOut: number
  points: string
}

/** One waiting trade the AI skipped when its price came. */
export interface SkippedTrade {
  id: number
  symbol: string
  direction: 'LONG' | 'SHORT'
  at: string
  entry: string
  reason: string
  outcome: 'TARGET' | 'STOP' | 'RAN_OUT' | null
  points: string | null
}
