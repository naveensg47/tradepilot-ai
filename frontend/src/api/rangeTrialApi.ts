import { getAuthJson, requestJson } from './http'
import type { RangeTrial } from './rangeTrialTypes'

const RANGE_TRIAL_API = '/api/v1/autopilot/range-trial'

/** Query key of the sideways trial, shared by the Trades page and Home. */
export const RANGE_TRIAL_KEY = ['autopilot', 'range-trial'] as const

/** The sideways trial's switch and results. */
export function fetchRangeTrial(): Promise<RangeTrial> {
  return getAuthJson<RangeTrial>(RANGE_TRIAL_API)
}

/**
 * Starts or parks the sideways trial; a running trade keeps its stop, target and time limit.
 *
 * @param enabled true to let new trades start
 */
export function setRangeTrial(enabled: boolean): Promise<RangeTrial> {
  return requestJson<RangeTrial>(RANGE_TRIAL_API, { method: 'PUT', auth: true, body: { enabled } })
}
