import { useQuery } from '@tanstack/react-query'
import { fetchInstruments } from '../api/marketApi'
import type { InstrumentInfo } from '../api/types'

/** Contract specifications rarely change, so one load per hour is plenty. */
const ONE_HOUR = 3_600_000

/**
 * Followed instruments keyed by symbol, used for tick sizes. Empty while loading or if the
 * backend is down; formatters then show exact digits instead of failing.
 */
export function useInstruments(): Readonly<Record<string, InstrumentInfo>> {
  const { data } = useQuery({
    queryKey: ['market', 'instruments'],
    queryFn: fetchInstruments,
    staleTime: ONE_HOUR,
    select: (list) => Object.fromEntries(list.map((i) => [i.symbol, i])),
  })
  return data ?? {}
}
