import { getAuthJson, requestJson } from './http'
import type { AdoptedStrategy, SearchRequest, StrategySearch } from './researchTypes'

const SEARCHES_API = '/api/v1/strategy-searches'
const ADOPTED_API = '/api/v1/adopted-strategies'
const PLAYBOOKS_API = '/api/v1/adopted-playbooks'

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
