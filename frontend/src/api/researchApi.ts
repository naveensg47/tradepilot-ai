import { getAuthJson, requestJson } from './http'
import type {
  AdoptedStrategy,
  SearchRequest,
  StrategyHealth,
  StrategyHealthOverview,
  StrategyLive,
  StrategyRecord,
  StrategySearch,
} from './researchTypes'
import { venueParam, type Venue } from './venueApi'

const SEARCHES_API = '/api/v1/strategy-searches'
const ADOPTED_API = '/api/v1/adopted-strategies'
const PLAYBOOKS_API = '/api/v1/adopted-playbooks'
const HEALTH_API = '/api/v1/strategy-health'

/**
 * Starts a strategy search in the background (ADR-0029). No AI call; live settings never change.
 *
 * @param request instruments, years and styles
 */
export function startSearch(request: SearchRequest): Promise<StrategySearch> {
  return requestJson<StrategySearch>(SEARCHES_API, { method: 'POST', auth: true, body: request })
}

/** Past searches, newest first, without results. */
export function fetchSearches(limit = 10): Promise<StrategySearch[]> {
  return getAuthJson<StrategySearch[]>(`${SEARCHES_API}?limit=${limit}`)
}

/**
 * One search with what it found.
 *
 * @param id search id
 */
export function fetchSearch(id: number): Promise<StrategySearch> {
  return getAuthJson<StrategySearch>(`${SEARCHES_API}/${id}`)
}

/** Strategies in use, one per instrument and style at most. */
export function fetchAdopted(): Promise<AdoptedStrategy[]> {
  return getAuthJson<AdoptedStrategy[]>(ADOPTED_API)
}

/** What each strategy in use did live: newest check and real trades (ADR-0136). */
export function fetchStrategyLive(): Promise<StrategyLive[]> {
  return getAuthJson<StrategyLive[]>(`${ADOPTED_API}/live`)
}

/**
 * How often each strategy won in our own closed trades, the AI's own ideas included.
 *
 * @param venue which Delta account; the one in use when left out
 */
export function fetchStrategyRecords(venue?: Venue): Promise<StrategyRecord[]> {
  return getAuthJson<StrategyRecord[]>(`/api/v1/strategy-records${venueParam(venue, '?')}`)
}

/**
 * Adopts a found strategy for its instrument and style, replacing the one in use.
 *
 * @param searchId the search
 * @param candidateId the strategy's id in it
 */
export function adoptStrategy(searchId: number, candidateId: string): Promise<AdoptedStrategy> {
  return requestJson<AdoptedStrategy>(ADOPTED_API, {
    method: 'POST',
    auth: true,
    body: { searchId, candidateId },
  })
}

/**
 * Adopts a regime playbook for its instrument and style, replacing what was in use (ADR-0032).
 *
 * @param searchId the search
 * @param playbookId the playbook's id in it
 * @returns the adopted parts
 */
export function adoptPlaybook(searchId: number, playbookId: string): Promise<AdoptedStrategy[]> {
  return requestJson<AdoptedStrategy[]>(PLAYBOOKS_API, {
    method: 'POST',
    auth: true,
    body: { searchId, playbookId },
  })
}

/**
 * Stops using an adopted strategy; for a playbook part, the whole playbook.
 *
 * @param id adoption id
 */
export function retireStrategy(id: number): Promise<void> {
  return requestJson<void>(`${ADOPTED_API}/${id}`, { method: 'DELETE', auth: true })
}

/**
 * Ends the trial of a new strategy early, so it trades from its next signal (ADR-0148).
 *
 * @param id adoption id; for a playbook part, the whole playbook starts
 */
export function startStrategyNow(id: number): Promise<void> {
  return requestJson<void>(`${ADOPTED_API}/live/${id}/start`, { method: 'POST', auth: true })
}

/** Newest health check of each adopted strategy and what the checks did (ADR-0067). */
export function fetchStrategyHealth(): Promise<StrategyHealthOverview> {
  return getAuthJson<StrategyHealthOverview>(HEALTH_API)
}

/** Checks every adopted strategy now; may take a minute when one needs a replacement search. */
export function checkStrategyHealthNow(): Promise<StrategyHealth[]> {
  return requestJson<StrategyHealth[]>(`${HEALTH_API}/check`, { method: 'POST', auth: true })
}
