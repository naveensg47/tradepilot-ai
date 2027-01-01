import { getAuthJson, requestJson } from './http'
import type { TradingStyle } from './researchTypes'
import type { AccountStrategies, StrategyLeague } from './workshopTypes'

const base = (account: string) => `/api/v1/accounts/${account}`

/** Places, the newest search and its finds. */
export function fetchAccountStrategies(account: string): Promise<AccountStrategies> {
  return getAuthJson<AccountStrategies>(`${base(account)}/strategies`)
}

/** Starts a search on past prices in the background. */
export function startStrategySearch(account: string): Promise<void> {
  return requestJson<void>(`${base(account)}/strategies/search`, { method: 'POST', auth: true })
}

/** Uses a strategy in its market and trade type. */
export function pickStrategy(account: string, strategyId: string): Promise<void> {
  return requestJson<void>(`${base(account)}/strategies/${strategyId}/use`, {
    method: 'PUT',
    auth: true,
  })
}

/** Goes back to the account's own rule in one place. */
export function stopStrategy(account: string, market: string, type: TradingStyle): Promise<void> {
  return requestJson<void>(`${base(account)}/strategies/in-use/${market}/${type}`, {
    method: 'DELETE',
    auth: true,
  })
}

/** The league table. */
export function fetchLeague(account: string): Promise<StrategyLeague> {
  return getAuthJson<StrategyLeague>(`${base(account)}/league`)
}

/** Lets a found strategy join the league. */
export function joinLeague(account: string, strategyId: string): Promise<void> {
  return requestJson<void>(`${base(account)}/league/${strategyId}`, { method: 'PUT', auth: true })
}

/** Takes a member out of the league. */
export function leaveLeague(account: string, memberId: number): Promise<void> {
  return requestJson<void>(`${base(account)}/league/members/${memberId}`, {
    method: 'DELETE',
    auth: true,
  })
}
