import { useQuery } from '@tanstack/react-query'
import { useCallback } from 'react'
import { useSearchParams } from 'react-router'
import { VENUE_KEY, fetchVenue, type Venue } from '../api/venueApi'

/** Name of the choice in the page address. */
const PARAM = 'account'

/** Whose results a page shows. */
export interface AccountChoice {
  /** The Delta account on screen; undefined when it could not be read, then the backend picks. */
  account: Venue | undefined
  setAccount: (next: Venue) => void
  /** False until it is known which account to show, so a page does not load the wrong one first. */
  ready: boolean
}

/**
 * Which Delta account's results a page shows (ADR-0153): the one in use, until the trader picks the
 * other. Kept in the page address, like the date filter, so it survives opening a trade.
 */
export function useAccountChoice(): AccountChoice {
  const [search, setSearch] = useSearchParams()
  const inUse = useQuery({ queryKey: VENUE_KEY, queryFn: fetchVenue, refetchInterval: 30_000 })
  const asked = search.get(PARAM)
  const chosen: Venue | undefined = asked === 'LIVE' || asked === 'TESTNET' ? asked : undefined
  const setAccount = useCallback(
    (next: Venue) =>
      setSearch(
        (current) => {
          const changed = new URLSearchParams(current)
          changed.set(PARAM, next)
          return changed
        },
        { replace: true, preventScrollReset: true },
      ),
    [setSearch],
  )
  return {
    account: chosen ?? inUse.data?.venue,
    setAccount,
    // One failed try is enough to go on, so running trades never wait for the retries.
    ready: chosen !== undefined || !inUse.isPending || inUse.failureCount > 0,
  }
}
