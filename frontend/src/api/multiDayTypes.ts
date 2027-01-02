/** What one market waits for (ADR-0130). Prices are plain numbers from the backend. */
export interface MultiDayMarket {
  symbol: string
  /** An hourly close above this starts a buy; null with too little history. */
  buyAbove: number | null
  /** An hourly close below this starts a sell; null with too little history. */
  sellBelow: number | null
  /** Whether a trade may also start at weekends and on holidays (ADR-0207); missing on an older server. */
  startsInPauses?: boolean
  /** What the newest hourly check found; null before the first one. */
  note: string | null
}

/** The multi-day breakouts card: the switch and what each market waits for. */
export interface MultiDay {
  enabled: boolean
  /** Most open at once over all markets. */
  maxOpen: number
  markets: MultiDayMarket[]
}
