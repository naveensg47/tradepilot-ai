import type { ReactNode } from 'react'
import { LivePricesContext } from './livePricesContext'
import { useLivePrices } from './useLivePrices'

/** Opens the live price stream once for everything inside it (the signed-in app shell). */
export function LivePricesProvider({ children }: { children: ReactNode }) {
  const prices = useLivePrices()
  return <LivePricesContext.Provider value={prices}>{children}</LivePricesContext.Provider>
}
