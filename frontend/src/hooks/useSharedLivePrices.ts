import { useContext } from 'react'
import { LivePricesContext } from './livePricesContext'
import type { LivePrices } from './useLivePrices'

/**
 * Returns the live prices shared through LivePricesProvider.
 *
 * @throws Error when used outside LivePricesProvider
 */
export function useSharedLivePrices(): LivePrices {
  const prices = useContext(LivePricesContext)
  if (!prices) {
    throw new Error('useSharedLivePrices must be used inside <LivePricesProvider>')
  }
  return prices
}
