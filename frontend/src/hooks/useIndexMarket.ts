import { useSearchParams } from 'react-router'
import { INDEX_MARKETS } from '../lib/indexes'

/**
 * The index a page shows, kept in its address (?market=SENSEX), so a reload, a bookmark and a link
 * from Home open the right one. Nifty 50 when none or an unknown one is given.
 */
export function useIndexMarket(): [string, (market: string) => void] {
  const [params, setParams] = useSearchParams()
  const asked = params.get('market')
  const market = INDEX_MARKETS.find((m) => m.key === asked)?.key ?? INDEX_MARKETS[0].key
  return [market, (next) => setParams({ market: next }, { replace: true })]
}
