import { marketHours, type MarketHours } from '../lib/rightNow'
import { useInstruments } from './useInstruments'
import { useClosuresQuery } from './useMarketClosures'

/** The markets the app trades, used until the backend's own list has loaded. */
const USUAL_MARKETS = ['BTCUSD', 'XAUTUSD']

/**
 * Which markets are closed now and whether that is all of them (ADR-0162). `loading` is true until
 * the first answer, so a page does not say "Ready to trade" for a moment on a closed market.
 */
export function useMarketHours(): MarketHours & { loading: boolean } {
  const closures = useClosuresQuery()
  const symbols = Object.keys(useInstruments())
  return {
    ...marketHours(closures.data ?? [], symbols.length > 0 ? symbols : USUAL_MARKETS),
    loading: closures.isPending,
  }
}
