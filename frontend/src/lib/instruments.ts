/**
 * Human-friendly names for exchange symbols. The backend decides which instruments are streamed
 * (tradepilot.marketdata.live.symbols); this table only labels them. An unknown symbol is shown as
 * is, so adding an instrument on the backend never breaks the UI.
 */
const NAMES: Readonly<Record<string, string>> = {
  BTCUSD: 'Bitcoin',
  // Delta India has no XAUUSD; XAUTUSD is the Tether Gold perpetual, which tracks spot gold.
  XAUTUSD: 'Gold (Tether Gold)',
  PAXGUSD: 'Gold (PAX Gold)',
}

/**
 * Returns the display name of a symbol, or null when there is none.
 *
 * @param symbol exchange symbol, for example "XAUTUSD"
 */
export function instrumentName(symbol: string): string | null {
  return NAMES[symbol.toUpperCase()] ?? null
}
