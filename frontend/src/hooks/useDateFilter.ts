import { useCallback, useMemo } from 'react'
import { useSearchParams } from 'react-router'
import type { TimeRange } from '../api/timeRange'
import {
  dateFilterPhrase,
  dateFilterText,
  dayOf,
  filterRange,
  parseDateFilter,
  type DateFilter,
  type DatePreset,
} from '../lib/dateFilter'
import { useNow } from './useNow'

/** A list's date filter and what it means right now. */
export interface DateFilterState {
  filter: DateFilter
  setFilter: (next: DateFilter) => void
  /** The moments to ask the backend for; empty for no filter. */
  range: TimeRange
  /** True when a date is chosen, false for "Latest". */
  active: boolean
  /** The filter inside a sentence, for example "yesterday"; empty for no filter. */
  phrase: string
  /** Today's day in India, yyyy-MM-dd. */
  today: string
}

/**
 * A list's date filter, kept in the page address so it survives opening a trade and going back, and
 * so it can be bookmarked. "Today" moves on by itself at midnight in India.
 *
 * @param param name in the address; give each list on a page its own
 * @param fallback the choice when the address has none
 */
export function useDateFilter(param = 'dates', fallback: DatePreset = 'any'): DateFilterState {
  const [search, setSearch] = useSearchParams()
  const today = dayOf(useNow(30_000))
  const text = search.get(param)
  const setFilter = useCallback(
    (next: DateFilter) =>
      setSearch(
        (current) => {
          const changed = new URLSearchParams(current)
          if (next.preset === fallback) changed.delete(param)
          else changed.set(param, dateFilterText(next))
          return changed
        },
        { replace: true, preventScrollReset: true },
      ),
    [setSearch, param, fallback],
  )
  return useMemo(() => {
    const filter = parseDateFilter(text, fallback)
    return {
      filter,
      setFilter,
      range: filterRange(filter, today),
      active: filter.preset !== 'any',
      phrase: dateFilterPhrase(filter),
      today,
    }
  }, [text, fallback, setFilter, today])
}
