import { createContext } from 'react'
import type { LivePrices } from './useLivePrices'

/** Live prices shared by every page, so the app keeps one price stream open, not one per page. */
export const LivePricesContext = createContext<LivePrices | null>(null)
