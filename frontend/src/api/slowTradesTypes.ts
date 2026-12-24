/** One slow practice trade (ADR-0130). Prices are plain numbers from the backend. */
export interface SlowTrade {
  id: number
  symbol: string
  direction: 'LONG' | 'SHORT'
  status: 'OPEN' | 'TARGET' | 'STOPPED'
  openedAt: string
  entry: number
  stop: number
  target: number
  closedAt: string | null
  exitPrice: number | null
  /** Points after costs; null while open. */
  resultPoints: number | null
  /** Result as a multiple of the amount risked; null while open. */
  resultR: number | null
  /** Newest hourly close while open. */
  lastPrice: number | null
  checkedAt: string | null
}

/** The switch, the record so far and every slow practice trade, newest first. */
export interface SlowTrades {
  enabled: boolean
  closed: number
  won: number
  /** Sum of the results, in amounts risked. */
  totalR: number
  trades: SlowTrade[]
}
