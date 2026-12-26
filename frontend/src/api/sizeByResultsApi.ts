import { getAuthJson } from './http'
import type { SizeByResults } from './sizeByResultsTypes'

/** Which markets and trade types trade smaller because they lost lately (ADR-0138). */
export function fetchSizeByResults(): Promise<SizeByResults> {
  return getAuthJson<SizeByResults>('/api/v1/autopilot/size-by-results')
}
