import { getAuthJson, requestJson } from './http'
import type { NewsMove } from './newsMoveTypes'

const NEWS_MOVE_API = '/api/v1/autopilot/news-move'

/** Query key of the news trades, shared by the News page and Home. */
export const NEWS_MOVE_KEY = ['autopilot', 'news-move'] as const

/** The switch, results and newest releases of the news trades. */
export function fetchNewsMove(): Promise<NewsMove> {
  return getAuthJson<NewsMove>(NEWS_MOVE_API)
}

/**
 * Starts or parks news trades; a running trade keeps its stop, target and time limit.
 *
 * @param enabled true to let new trades start
 */
export function setNewsMove(enabled: boolean): Promise<NewsMove> {
  return requestJson<NewsMove>(NEWS_MOVE_API, { method: 'PUT', auth: true, body: { enabled } })
}
