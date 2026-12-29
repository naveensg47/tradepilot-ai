/** What one market and trade type gets from its recent results (ADR-0138). */
export interface SizeByResultsRow {
  symbol: string
  style: 'SCALP' | 'INTRADAY' | 'SWING'
  /** Share of the usual size, "1" when nothing is cut. */
  share: string | number
  /** TYPE: its own trades; MARKET: all of the market's; TOO_FEW: not enough to judge. */
  basis: 'TYPE' | 'MARKET' | 'TOO_FEW'
  /** Newest closed trades the average covers. */
  trades: number
  /** How many of them made money after fees. */
  winners: number
  /** Average result per unit of money risked, or null without trades. */
  averageR: string | number | null
}

/** Which markets and trade types trade smaller because they lost lately. */
export interface SizeByResults {
  enabled: boolean
  rows: SizeByResultsRow[]
}
