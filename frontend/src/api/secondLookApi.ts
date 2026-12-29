import { getAuthJson } from './http'
import type { SecondLooks } from './secondLookTypes'

/** The AI's second looks before entering, last 30 days (ADR-0134). */
export function fetchSecondLooks(): Promise<SecondLooks> {
  return getAuthJson<SecondLooks>('/api/v1/insights/second-looks')
}
