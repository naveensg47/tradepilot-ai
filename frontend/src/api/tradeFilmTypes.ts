import type { ReplayBar } from './dayReplayTypes'
import type { IndexTrade } from './indexesTypes'

/** Shapes of the trade film (ADR-0206); they mirror the Java records. */

/** Where the words of a moment come from. */
export type FilmStepKind = 'READ' | 'PLAN' | 'RULE' | 'SECOND_LOOK' | 'OPINION' | 'TRADE' | 'REVIEW'

/** One moment: what was thought or done. */
export interface FilmStep {
  at: string
  kind: FilmStepKind
  /** Audit step, direction of a read, or verdict; null when there is none. */
  code: string | null
  text: string
}

/** Candles around a trade and where its film starts. */
export interface FilmCandles {
  from: string
  candleSeconds: number
  candles: ReplayBar[]
  note: string | null
}

/** GET /api/v1/autopilot/trades/{id}/film. */
export interface TradeFilm extends FilmCandles {
  steps: FilmStep[]
}

/** GET /api/v1/indexes/trades/{id}/film. */
export interface IndexTradeFilm extends FilmCandles {
  trade: IndexTrade
}
