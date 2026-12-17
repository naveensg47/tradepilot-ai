import type { GamePlanCard } from './gamePlanTypes'
import { getAuthJson, requestJson } from './http'

const GAME_PLAN_API = '/api/v1/game-plan'

/** Today's morning game plan (ADR-0080). */
export function fetchGamePlan(): Promise<GamePlanCard> {
  return getAuthJson<GamePlanCard>(GAME_PLAN_API)
}

/** Makes a new plan now (one AI call); refused with 429 within 30 minutes of the last one. */
export function refreshGamePlan(): Promise<GamePlanCard> {
  return requestJson<GamePlanCard>(`${GAME_PLAN_API}/refresh`, { method: 'POST', auth: true })
}
