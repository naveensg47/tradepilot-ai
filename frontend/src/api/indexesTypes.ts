/** What one Indian index waits for (ADR-0195). Prices are plain numbers; days are ISO dates. */
export interface IndexMarket {
  key: string
  name: string
  /** Units in one futures lot. */
  lotSize: number
  /** Newest price; null before the first read. */
  last: number | null
  /** Trading day of that price. */
  lastDay: string | null
  /** When prices were last read. */
  checkedAt: string | null
  /** A daily close above this makes a buy. */
  buyAbove: number | null
  /** A daily close below this makes a sell. */
  sellBelow: number | null
  /** What the newest check found. */
  note: string
}

/** WAITING for the next open, RUNNING, or ended at its TARGET or STOPPED. */
export type IndexSuggestionState = 'WAITING' | 'RUNNING' | 'TARGET' | 'STOPPED'

/** One suggested trade, followed on paper. Prices are null until it starts or ends. */
export interface IndexSuggestion {
  id: number
  market: string
  signalDay: string
  side: 'BUY' | 'SELL'
  state: IndexSuggestionState
  stopPoints: number
  targetPoints: number
  lotSize: number
  entryDay: string | null
  entry: number | null
  stop: number | null
  target: number | null
  exitDay: string | null
  exit: number | null
  /** Points won or lost after costs; null until it ends. */
  netPoints: number | null
}

/** Everything the Nifty and Sensex page shows. */
export interface Indexes {
  enabled: boolean
  markets: IndexMarket[]
  /** Newest first. */
  suggestions: IndexSuggestion[]
}
