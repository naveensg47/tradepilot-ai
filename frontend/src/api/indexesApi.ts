import { getAuthJson } from './http'
import type { Indexes } from './indexesTypes'

/** Query key of the Nifty and Sensex suggestions. */
export const INDEXES_KEY = ['indexes'] as const

/** What each index waits for and every suggestion with its paper result (ADR-0195). */
export function fetchIndexes(): Promise<Indexes> {
  return getAuthJson<Indexes>('/api/v1/indexes')
}
