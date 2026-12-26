import type { AiScoreboard, AiTest, AiTestOptions, AiTestRequest } from './aiTestTypes'
import { getAuthJson, requestJson } from './http'

const API = '/api/v1/ai-tests'

/** What can be tested and what it would cost (ADR-0137). */
export function fetchAiTestOptions(): Promise<AiTestOptions> {
  return getAuthJson<AiTestOptions>(`${API}/options`)
}

/** The newest tests, newest first. */
export function fetchAiTests(): Promise<AiTest[]> {
  return getAuthJson<AiTest[]>(API)
}

/** What all answers so far say. */
export function fetchAiScoreboard(): Promise<AiScoreboard> {
  return getAuthJson<AiScoreboard>(`${API}/scoreboard`)
}

/**
 * Starts a test. It costs money, inside the daily AI limit.
 *
 * @param request markets, past moments and versions of the instructions
 */
export function startAiTest(request: AiTestRequest): Promise<AiTest> {
  return requestJson<AiTest>(API, { method: 'POST', auth: true, body: request })
}

/**
 * Stops a test; answers already in keep counting.
 *
 * @param id the test
 */
export function stopAiTest(id: number): Promise<AiTest> {
  return requestJson<AiTest>(`${API}/${id}/stop`, { method: 'POST', auth: true })
}
